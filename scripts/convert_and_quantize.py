#!/usr/bin/env python3
"""
Download SimianLuo/LCM_Dreamshaper_v7 from Hugging Face, convert via the official
Diffusers -> LDM checkpoint converter, quantize UNet + CLIP to Q4_0 while keeping
the VAE decoder in FP16 for true color accuracy, and verify the generated GGUF
with an actual sd-cli inference smoke test before releasing.

Usage:
    pip install -r scripts/requirements.txt
    python scripts/convert_and_quantize.py --output models/lcm-dreamshaper-v7-q4_0-vae_f16.gguf
"""

from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

import numpy as np
import torch
from diffusers import StableDiffusionPipeline
from huggingface_hub import snapshot_download
from PIL import Image


REPO_ID = "SimianLuo/LCM_Dreamshaper_v7"

# stable-diffusion.cpp commit used ONLY for the sd-cli converter / smoke test in this script.
# (The Android app engine is pinned separately in app/src/main/cpp/CMakeLists.txt.)
SD_CPP_URL = "https://github.com/leejet/stable-diffusion.cpp.git"
SD_CPP_COMMIT = "9e2415c"

# sd-cli is case-sensitive: it accepts "q4_K" but rejects "q4_k" ("invalid weight format")
SD_CLI_TYPE_NAMES = {
    "q4_0": "q4_0",
    "q4_k": "q4_K",
    "q5_0": "q5_0",
    "q8_0": "q8_0",
}
OFFICIAL_CONVERTER_URL = (
    "https://raw.githubusercontent.com/huggingface/diffusers/v0.31.0/"
    "scripts/convert_diffusers_to_original_stable_diffusion.py"
)


def ensure_sd_cli(explicit_path: str | None, work_dir: Path) -> Path:
    if explicit_path:
        p = Path(explicit_path).expanduser().resolve()
        if not p.exists():
            raise FileNotFoundError(f"Provided --sd-cli path does not exist: {p}")
        return p

    on_path = shutil.which("sd-cli")
    if on_path:
        return Path(on_path)

    repo_dir = work_dir / "stable-diffusion.cpp"
    build_dir = repo_dir / "build"
    for candidate in (build_dir / "bin" / "sd-cli", build_dir / "sd-cli"):
        if candidate.exists():
            return candidate

    print("[2/5] Building sd-cli converter & verifier from leejet/stable-diffusion.cpp...")
    if not repo_dir.exists():
        # ggml / libwebp / libwebm are git submodules -> they MUST be checked out, otherwise cmake fails
        subprocess.run(["git", "clone", SD_CPP_URL, str(repo_dir)], check=True)
        subprocess.run(["git", "-C", str(repo_dir), "checkout", SD_CPP_COMMIT], check=True)
        subprocess.run(
            ["git", "-C", str(repo_dir), "submodule", "update", "--init", "--recursive", "--depth", "1"],
            check=True,
        )
    subprocess.run(
        ["cmake", "-S", str(repo_dir), "-B", str(build_dir), "-DCMAKE_BUILD_TYPE=Release", "-DCMAKE_POLICY_VERSION_MINIMUM=3.5"],
        check=True,
    )
    subprocess.run(
        ["cmake", "--build", str(build_dir), "--target", "sd-cli", f"-j{os.cpu_count() or 4}"],
        check=True,
    )
    for candidate in (build_dir / "bin" / "sd-cli", build_dir / "sd-cli"):
        if candidate.exists():
            return candidate
    raise FileNotFoundError("Compiled sd-cli binary was not found in build directory.")


def compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while chunk := f.read(1024 * 1024):
            h.update(chunk)
    return h.hexdigest()


def verify_rendered_image(image_path: Path) -> tuple[float, int]:
    if not image_path.exists():
        raise RuntimeError(f"Smoke-test image missing: {image_path}")
    img = Image.open(image_path).convert("RGB")
    arr = np.asarray(img, dtype=np.float32)
    stddev = float(arr.std())
    dynamic_range = int(arr.max() - arr.min())
    print(f"  Smoke-test stats -> size={img.size}, stddev={stddev:.2f}, range={dynamic_range}")
    if stddev < 8.0 or dynamic_range < 50:
        raise RuntimeError(
            f"Smoke-test failed! Generated image appears flat/blank "
            f"(stddev={stddev:.2f}, range={dynamic_range}). Aborting release."
        )
    return stddev, dynamic_range


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Convert & quantize LCM_Dreamshaper_v7 to ~660MB GGUF for Android 4GB RAM"
    )
    parser.add_argument("--repo", default=REPO_ID, help="Hugging Face Diffusers model repository ID")
    parser.add_argument(
        "--output",
        default="models/lcm-dreamshaper-v7-q4_0-vae_f16.gguf",
        help="Output GGUF file path",
    )
    parser.add_argument(
        "--quant-type",
        default="q4_0",
        type=str.lower,
        choices=["q4_0", "q4_k", "q5_0", "q8_0"],
        help="UNet/CLIP quantization type (q4_0 is fastest on ARMv8 phones and ~668 MB)",
    )
    parser.add_argument("--sd-cli", default=None, help="Path to compiled stable-diffusion.cpp sd-cli executable")
    parser.add_argument("--cache-dir", default=".hf_cache", help="Local Hugging Face snapshot cache directory")
    parser.add_argument("--skip-smoke-test", action="store_true", help="Skip sd-cli test render validation")
    args = parser.parse_args()

    out_path = Path(args.output).resolve()
    out_path.parent.mkdir(parents=True, exist_ok=True)
    preview_path = out_path.parent / "sample_preview.png"

    print(f"[1/5] Downloading {args.repo} from Hugging Face...")
    snapshot_dir = Path(
        snapshot_download(
            repo_id=args.repo,
            cache_dir=args.cache_dir,
            ignore_patterns=[
                "*.onnx",
                "*.onnx_data",
                "*.msgpack",
                "*.h5",
                "*LCM_Dreamshaper_v7_4k*",
                "safety_checker/*",
                "feature_extractor/*",
            ],
        )
    )

    sd_cli_bin = ensure_sd_cli(args.sd_cli, Path(args.cache_dir).resolve())

    with tempfile.TemporaryDirectory(prefix="lcm_convert_") as tmp_str:
        tmp_dir = Path(tmp_str)
        bin_pipeline_dir = tmp_dir / "diffusers_bin"
        converter_script = tmp_dir / "convert_diffusers_to_original_stable_diffusion.py"
        merged_safetensors = tmp_dir / "lcm-dreamshaper-v7-fp16.safetensors"

        print("[3/5] Converting Diffusers weights to standard FP16 SD 1.5 checkpoint...")
        pipe = StableDiffusionPipeline.from_pretrained(
            str(snapshot_dir),
            torch_dtype=torch.float16,
            safety_checker=None,
            feature_extractor=None,
            requires_safety_checker=False,
        )
        pipe.save_pretrained(str(bin_pipeline_dir), safe_serialization=True)
        del pipe

        urllib.request.urlretrieve(OFFICIAL_CONVERTER_URL, converter_script)
        subprocess.run(
            [
                sys.executable,
                str(converter_script),
                "--model_path",
                str(bin_pipeline_dir),
                "--checkpoint_path",
                str(merged_safetensors),
                "--use_safetensors",
                "--half",
            ],
            check=True,
        )

        print(f"[4/5] Quantizing UNet+CLIP to {args.quant_type.upper()} while keeping VAE Decoder in FP16...")
        subprocess.run(
            [
                str(sd_cli_bin),
                "-M",
                "convert",
                "-m",
                str(merged_safetensors),
                "-o",
                str(out_path),
                "--type",
                SD_CLI_TYPE_NAMES[args.quant_type.lower()],
                "--tensor-type-rules",
                r"^first_stage_model\.decoder\..*=f16,^first_stage_model\.post_quant_conv\..*=f16",
                "-v",
            ],
            check=True,
        )

    if not out_path.exists():
        print("Error: GGUF output was not created.", file=sys.stderr)
        return 1

    with open(out_path, "rb") as f:
        magic = f.read(4)
    if magic != b"GGUF":
        print(f"Error: Output file magic mismatch ({magic!r} != b'GGUF').", file=sys.stderr)
        return 1

    if not args.skip_smoke_test:
        print("[5/5] Running automated sd-cli smoke test (LCM 4 steps, 384x384, CFG 1.0)...")
        subprocess.run(
            [
                str(sd_cli_bin),
                "-m",
                str(out_path),
                "-p",
                "a vibrant red apple on a sunlit oak table, crisp editorial photo",
                "--sampling-method",
                "lcm",
                "--scheduler",
                "lcm",
                "--steps",
                "4",
                "--cfg-scale",
                "1.0",
                "-W",
                "384",
                "-H",
                "384",
                "-s",
                "42",
                "-o",
                str(preview_path),
            ],
            check=True,
        )
        verify_rendered_image(preview_path)

    size_mb = out_path.stat().st_size / (1024.0 * 1024.0)
    sha256 = compute_sha256(out_path)
    sha_file = out_path.with_suffix(".gguf.sha256")
    sha_file.write_text(f"{sha256}  {out_path.name}\n", encoding="utf-8")

    print("Conversion & Verification Complete!")
    print(f"  Output File   : {out_path}")
    print(f"  Disk Size     : {size_mb:.2f} MB (4GB RAM budget target: 600-700 MB)")
    print(f"  SHA-256       : {sha256}")
    print(f"  Checksum File : {sha_file}")
    if preview_path.exists():
        print(f"  Smoke Preview : {preview_path}")
    if size_mb > 750.0:
        print("  Warning: Size exceeds 750 MB; use --quant-type q4_0 for tighter footprint.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
