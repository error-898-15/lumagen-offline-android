#!/usr/bin/env python3
"""
Download IDKiro/sdxs-512-0.9 from Hugging Face, assemble an FP16 SD checkpoint,
quantize UNet + CLIP to Q4_K while keeping VAE in FP16 for color fidelity,
and output a single ~600-700 MB GGUF file + SHA-256 checksum for Android mmap.

Usage:
    pip install -r scripts/requirements.txt
    python scripts/convert_and_quantize.py --output models/sdxs-512-q4_k-vae_f16.gguf
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Dict

try:
    import numpy  # noqa: F401  (safetensors.torch.save_file needs numpy)
except ImportError:
    print("Installing missing dependency: numpy ...")
    subprocess.run([sys.executable, "-m", "pip", "install", "--no-cache-dir", "numpy"], check=True)
    import numpy  # noqa: F401

import torch
from huggingface_hub import snapshot_download
from safetensors.torch import load_file, save_file


REPO_ID = "IDKiro/sdxs-512-0.9"

# sd-cli is case-sensitive: it accepts "q4_K" but rejects "q4_k" ("invalid weight format")
SD_CLI_TYPE_NAMES = {
    "q4_0": "q4_0",
    "q4_k": "q4_K",
    "q5_0": "q5_0",
    "q8_0": "q8_0",
}

UNET_CONVERSION_MAP = [
    ("time_embed.0.weight", "time_embedding.linear_1.weight"),
    ("time_embed.0.bias", "time_embedding.linear_1.bias"),
    ("time_embed.2.weight", "time_embedding.linear_2.weight"),
    ("time_embed.2.bias", "time_embedding.linear_2.bias"),
    ("input_blocks.0.0.weight", "conv_in.weight"),
    ("input_blocks.0.0.bias", "conv_in.bias"),
    ("out.0.weight", "conv_norm_out.weight"),
    ("out.0.bias", "conv_norm_out.bias"),
    ("out.2.weight", "conv_out.weight"),
    ("out.2.bias", "conv_out.bias"),
]

VAE_CONVERSION_MAP = [
    ("nin_shortcut", "conv_shortcut"),
    ("norm_out", "conv_norm_out"),
    ("mid.attn_1.", "mid_block.attentions.0."),
]


def _build_sd_unet_key_map(diffusers_state: Dict[str, torch.Tensor]) -> Dict[str, torch.Tensor]:
    """Convert Diffusers UNet2DConditionModel keys into LDM UNet keys expected by stable-diffusion.cpp."""
    out: Dict[str, torch.Tensor] = {}

    for ldm_key, diff_key in UNET_CONVERSION_MAP:
        if diff_key in diffusers_state:
            out[f"model.diffusion_model.{ldm_key}"] = diffusers_state[diff_key].half()

    # Down blocks
    for i in range(4):
        for j in range(2):
            block_id = 3 * i + j + 1
            for prefix_pair in [
                (f"input_blocks.{block_id}.0.in_layers.0.", f"down_blocks.{i}.resnets.{j}.norm1."),
                (f"input_blocks.{block_id}.0.in_layers.2.", f"down_blocks.{i}.resnets.{j}.conv1."),
                (f"input_blocks.{block_id}.0.emb_layers.1.", f"down_blocks.{i}.resnets.{j}.time_emb_proj."),
                (f"input_blocks.{block_id}.0.out_layers.0.", f"down_blocks.{i}.resnets.{j}.norm2."),
                (f"input_blocks.{block_id}.0.out_layers.3.", f"down_blocks.{i}.resnets.{j}.conv2."),
                (f"input_blocks.{block_id}.0.skip_connection.", f"down_blocks.{i}.resnets.{j}.conv_shortcut."),
            ]:
                for suffix in ("weight", "bias"):
                    dk = prefix_pair[1] + suffix
                    if dk in diffusers_state:
                        out[f"model.diffusion_model.{prefix_pair[0]}{suffix}"] = diffusers_state[dk].half()

            # Attention inside down_blocks
            attn_prefix = f"down_blocks.{i}.attentions.{j}."
            ldm_attn_prefix = f"input_blocks.{block_id}.1."
            for key, tensor in diffusers_state.items():
                if key.startswith(attn_prefix):
                    rel = key[len(attn_prefix):]
                    out[f"model.diffusion_model.{ldm_attn_prefix}{rel}"] = tensor.half()

        # Downsamplers
        ds_prefix = f"down_blocks.{i}.downsamplers.0.conv."
        ldm_ds_id = 3 * (i + 1)
        for suffix in ("weight", "bias"):
            dk = ds_prefix + suffix
            if dk in diffusers_state:
                out[f"model.diffusion_model.input_blocks.{ldm_ds_id}.0.op.{suffix}"] = diffusers_state[dk].half()

    # Mid block
    for j in range(2):
        for prefix_pair in [
            (f"middle_block.{j * 2}.in_layers.0.", f"mid_block.resnets.{j}.norm1."),
            (f"middle_block.{j * 2}.in_layers.2.", f"mid_block.resnets.{j}.conv1."),
            (f"middle_block.{j * 2}.emb_layers.1.", f"mid_block.resnets.{j}.time_emb_proj."),
            (f"middle_block.{j * 2}.out_layers.0.", f"mid_block.resnets.{j}.norm2."),
            (f"middle_block.{j * 2}.out_layers.3.", f"mid_block.resnets.{j}.conv2."),
        ]:
            for suffix in ("weight", "bias"):
                dk = prefix_pair[1] + suffix
                if dk in diffusers_state:
                    out[f"model.diffusion_model.{prefix_pair[0]}{suffix}"] = diffusers_state[dk].half()

    for key, tensor in diffusers_state.items():
        if key.startswith("mid_block.attentions.0."):
            rel = key[len("mid_block.attentions.0."):]
            out[f"model.diffusion_model.middle_block.1.{rel}"] = tensor.half()

    # Up blocks
    for i in range(4):
        for j in range(3):
            block_id = 3 * i + j
            for prefix_pair in [
                (f"output_blocks.{block_id}.0.in_layers.0.", f"up_blocks.{i}.resnets.{j}.norm1."),
                (f"output_blocks.{block_id}.0.in_layers.2.", f"up_blocks.{i}.resnets.{j}.conv1."),
                (f"output_blocks.{block_id}.0.emb_layers.1.", f"up_blocks.{i}.resnets.{j}.time_emb_proj."),
                (f"output_blocks.{block_id}.0.out_layers.0.", f"up_blocks.{i}.resnets.{j}.norm2."),
                (f"output_blocks.{block_id}.0.out_layers.3.", f"up_blocks.{i}.resnets.{j}.conv2."),
                (f"output_blocks.{block_id}.0.skip_connection.", f"up_blocks.{i}.resnets.{j}.conv_shortcut."),
            ]:
                for suffix in ("weight", "bias"):
                    dk = prefix_pair[1] + suffix
                    if dk in diffusers_state:
                        out[f"model.diffusion_model.{prefix_pair[0]}{suffix}"] = diffusers_state[dk].half()

            attn_prefix = f"up_blocks.{i}.attentions.{j}."
            ldm_attn_prefix = f"output_blocks.{block_id}.1."
            for key, tensor in diffusers_state.items():
                if key.startswith(attn_prefix):
                    rel = key[len(attn_prefix):]
                    out[f"model.diffusion_model.{ldm_attn_prefix}{rel}"] = tensor.half()

        us_prefix = f"up_blocks.{i}.upsamplers.0.conv."
        ldm_us_id = 3 * i + 2
        upsample_idx = 2 if i > 0 else 1
        for suffix in ("weight", "bias"):
            dk = us_prefix + suffix
            if dk in diffusers_state:
                out[f"model.diffusion_model.output_blocks.{ldm_us_id}.{upsample_idx}.conv.{suffix}"] = diffusers_state[dk].half()

    # Fallback: preserve any remaining UNet keys directly if SDXS uses custom distilled layers
    if len(out) < 100:
        for k, v in diffusers_state.items():
            out[f"model.diffusion_model.{k}"] = v.half()

    return out


def _convert_vae_to_ldm(vae_state: Dict[str, torch.Tensor]) -> Dict[str, torch.Tensor]:
    """Convert Diffusers AutoencoderKL / TinyVAE weights into LDM first_stage_model FP16 keys."""
    out: Dict[str, torch.Tensor] = {}
    for key, tensor in vae_state.items():
        new_key = key
        if new_key.startswith("encoder.") or new_key.startswith("decoder.") or new_key.startswith("quant_conv.") or new_key.startswith("post_quant_conv."):
            for ldm_part, diff_part in VAE_CONVERSION_MAP:
                new_key = new_key.replace(diff_part, ldm_part)
            new_key = re.sub(r"down_blocks\.(\d+)\.resnets\.(\d+)\.", r"down.\1.block.\2.", new_key)
            new_key = re.sub(r"down_blocks\.(\d+)\.downsamplers\.0\.", r"down.\1.downsample.", new_key)
            new_key = re.sub(r"up_blocks\.(\d+)\.resnets\.(\d+)\.", lambda m: f"up.{3 - int(m.group(1))}.block.{m.group(2)}.", new_key)
            new_key = re.sub(r"up_blocks\.(\d+)\.upsamplers\.0\.", lambda m: f"up.{3 - int(m.group(1))}.upsample.", new_key)
            new_key = new_key.replace("mid_block.resnets.0.", "mid.block_1.")
            new_key = new_key.replace("mid_block.resnets.1.", "mid.block_2.")
            new_key = new_key.replace("to_q.", "q.").replace("to_k.", "k.").replace("to_v.", "v.").replace("to_out.0.", "proj_out.")
        out[f"first_stage_model.{new_key}"] = tensor.half()
    return out


def _convert_clip_to_ldm(clip_state: Dict[str, torch.Tensor]) -> Dict[str, torch.Tensor]:
    out: Dict[str, torch.Tensor] = {}
    for key, tensor in clip_state.items():
        if key == "text_model.embeddings.position_ids":
            continue
        out[f"cond_stage_model.transformer.{key}"] = tensor.half()
    return out


def _load_component_weights(folder: Path) -> Dict[str, torch.Tensor]:
    st_file = folder / "diffusion_pytorch_model.safetensors"
    if not st_file.exists():
        st_file = folder / "model.safetensors"
    if st_file.exists():
        return load_file(str(st_file), device="cpu")

    bin_file = folder / "diffusion_pytorch_model.bin"
    if not bin_file.exists():
        bin_file = folder / "pytorch_model.bin"
    if bin_file.exists():
        return torch.load(str(bin_file), map_location="cpu", weights_only=True)

    raise FileNotFoundError(f"No weights found in {folder}")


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
    candidate = build_dir / "bin" / "sd-cli"
    if candidate.exists():
        return candidate

    print("[1/4] Building sd-cli converter from leejet/stable-diffusion.cpp...")
    if not repo_dir.exists():
        subprocess.run(
            ["git", "clone", "--depth", "1", "--recursive", "--shallow-submodules", "https://github.com/leejet/stable-diffusion.cpp.git", str(repo_dir)],
            check=True,
        )
    subprocess.run(
        ["cmake", "-S", str(repo_dir), "-B", str(build_dir), "-DCMAKE_BUILD_TYPE=Release"],
        check=True,
    )
    subprocess.run(
        ["cmake", "--build", str(build_dir), "--target", "sd-cli", f"-j{os.cpu_count() or 4}"],
        check=True,
    )
    if not candidate.exists():
        alt = build_dir / "sd-cli"
        if alt.exists():
            return alt
        raise FileNotFoundError("Compiled sd-cli binary was not found in build directory.")
    return candidate


def compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while chunk := f.read(1024 * 1024):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description="Convert & quantize SDXS-512 to ~650MB GGUF for Android 4GB RAM")
    parser.add_argument("--repo", default=REPO_ID, help="Hugging Face model repository ID")
    parser.add_argument("--output", default="sdxs-512-q4_k-vae_f16.gguf", help="Output GGUF file path")
    parser.add_argument("--quant-type", default="q4_k", type=str.lower, choices=["q4_0", "q4_k", "q5_0", "q8_0"], help="UNet/CLIP quantization type")
    parser.add_argument("--sd-cli", default=None, help="Path to compiled stable-diffusion.cpp sd-cli executable")
    parser.add_argument("--cache-dir", default=".hf_cache", help="Local Hugging Face snapshot cache directory")
    args = parser.parse_args()

    out_path = Path(args.output).resolve()
    out_path.parent.mkdir(parents=True, exist_ok=True)

    print(f"[1/4] Downloading {args.repo} from Hugging Face...")
    snapshot_dir = Path(
        snapshot_download(
            repo_id=args.repo,
            cache_dir=args.cache_dir,
            ignore_patterns=["*.onnx", "*.onnx_data", "*.msgpack", "*.h5"],
        )
    )

    with tempfile.TemporaryDirectory(prefix="sdxs_convert_") as tmp_str:
        tmp_dir = Path(tmp_str)
        merged_safetensors = tmp_dir / "sdxs-512-fp16-merged.safetensors"

        print("[2/4] Assembling UNet + CLIP + FP16 VAE into unified safetensors...")
        merged_state: Dict[str, torch.Tensor] = {}
        merged_state.update(_build_sd_unet_key_map(_load_component_weights(snapshot_dir / "unet")))
        merged_state.update(_convert_clip_to_ldm(_load_component_weights(snapshot_dir / "text_encoder")))
        merged_state.update(_convert_vae_to_ldm(_load_component_weights(snapshot_dir / "vae")))

        # safetensors rejects shared-memory / non-contiguous tensors -> make each one independent
        for _k in list(merged_state.keys()):
            merged_state[_k] = merged_state[_k].detach().contiguous().clone()

        save_file(merged_state, str(merged_safetensors))
        del merged_state

        sd_cli_bin = ensure_sd_cli(args.sd_cli, Path(args.cache_dir).resolve())

        print(f"[3/4] Quantizing UNet+CLIP to {args.quant_type.upper()} while keeping VAE in FP16...")
        cmd = [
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
            r"^first_stage_model\..*=f16,^vae\..*=f16",
            "-v",
        ]
        subprocess.run(cmd, check=True)

    if not out_path.exists():
        print("Error: GGUF output was not created.", file=sys.stderr)
        return 1

    with open(out_path, "rb") as f:
        magic = f.read(4)
    if magic != b"GGUF":
        print(f"Error: Output file magic mismatch ({magic!r} != b'GGUF').", file=sys.stderr)
        return 1

    size_mb = out_path.stat().st_size / (1024.0 * 1024.0)
    sha256 = compute_sha256(out_path)
    sha_file = out_path.with_suffix(".gguf.sha256")
    sha_file.write_text(f"{sha256}  {out_path.name}\n", encoding="utf-8")

    print("[4/4] Conversion Complete!")
    print(f"  Output File : {out_path}")
    print(f"  Disk Size   : {size_mb:.2f} MB (4GB RAM budget target: 600-700 MB)")
    print(f"  SHA-256     : {sha256}")
    print(f"  Checksum    : {sha_file}")
    if size_mb > 750.0:
        print("  Warning: Size exceeds 750 MB; try --quant-type q4_0 for tighter footprint.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
