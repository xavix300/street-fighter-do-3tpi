"""Aplica o acabamento fotográfico do sprite_spec.json aos packs HD alinhados.

Uso: python -B tools/normalizar_aparencia.py ORIGEM_HD PASTA_NOVA
A origem contém fighter_01_hd e fighter_02_hd. Requer Pillow e NumPy.
"""

import argparse
from dataclasses import dataclass
import json
from pathlib import Path
from shutil import copy2
from tempfile import TemporaryDirectory

import numpy as np
from PIL import Image


SPEC = Path(__file__).with_name("sprite_spec.json")
PROVENANCE_DIR = "_origem"
LUMA_FLOOR = 0.004
SRGB_VALUES = np.arange(256, dtype=np.float32) / 255
SRGB_TO_LINEAR = np.where(SRGB_VALUES <= 0.04045, SRGB_VALUES / 12.92,
                          ((SRGB_VALUES + 0.055) / 1.055) ** 2.4)


@dataclass
class Quadro:
    origem: Path
    caixa: tuple[int, int, int, int]
    pixels: np.ndarray


def luminancia(rgb):
    return rgb[..., 0] * 0.2126 + rgb[..., 1] * 0.7152 + rgb[..., 2] * 0.0722


def ler_quadro(path, size, margin):
    with Image.open(path) as image:
        if image.size != size or image.mode != "RGBA":
            raise ValueError(f"FAIL {path}: esperava um PNG RGBA de {size[0]} × {size[1]}")
        box = image.getchannel("A").getbbox()
        if box is None or min(box[0], box[1], size[0] - box[2], size[1] - box[3]) < margin:
            raise ValueError(f"FAIL {path}: silhueta vazia ou margem inferior a {margin} px")
        return Quadro(path, box, np.array(image.crop(box)))


def medir_tons(quadro, tone):
    rgba = quadro.pixels
    opaque = rgba[..., 3] >= tone["sample_alpha_min"]
    if not opaque.any():
        raise ValueError(f"FAIL {quadro.origem}: faltam píxeis opacos para medir a luz")
    light = luminancia(SRGB_TO_LINEAR[rgba[..., :3][opaque]])
    return np.percentile(np.log2(np.maximum(light, LUMA_FLOOR)), tone["luminance_percentiles"])


def suavizar(valores, radius, cyclic):
    padded = np.pad(valores, ((radius, radius), (0, 0)), mode="wrap" if cyclic else "edge")
    return np.mean([padded[i:i + len(valores)] for i in range(2 * radius + 1)], axis=0)


def calcular_ajustes(medidas, reference, tone, cyclic):
    spread = np.maximum(medidas[:, 2] - medidas[:, 0], 0.08)
    relative_contrast = (reference[2] - reference[0]) / spread
    strength = tone["strength"]
    cap = tone["max_exposure_shift_stops"]
    exposure = np.clip((reference[1] - medidas[:, 1]) * strength, -cap, cap)
    contrast = np.clip(1 + (relative_contrast - 1) * strength, *tone["contrast_limits"])
    # Suaviza a correção entre poses vizinhas para evitar cintilação no movimento.
    return suavizar(np.column_stack((exposure, contrast)), tone["temporal_radius_frames"], cyclic)


def offsets_in_region(radius):
    return sorted(
        ((dy, dx) for dy in range(-radius, radius + 1) for dx in range(-radius, radius + 1)
         if 0 < dx * dx + dy * dy <= radius * radius),
        key=lambda pos: pos[0] * pos[0] + pos[1] * pos[1],
    )


def cor_interior(rgba, y, x, config):
    pad = config["neighbor_radius_px"]
    mask = np.pad(rgba[..., 3] >= config["interior_alpha_min"], pad)
    rgb = np.pad(rgba[..., :3], ((pad, pad), (pad, pad), (0, 0)))
    pending = np.arange(len(x))
    interior = rgba[y, x, :3].copy()
    for dy, dx in offsets_in_region(pad):
        if not pending.size:
            break
        sy, sx = y[pending] + dy + pad, x[pending] + dx + pad
        found = mask[sy, sx]
        interior[pending[found]] = rgb[sy[found], sx[found]]
        pending = pending[~found]
    return interior.astype(np.float32) / 255


def excesso_verde(rgb):
    return rgb[:, 1] - np.maximum(rgb[:, 0], rgb[:, 2])


def limpar_halos(rgba, config):
    alpha = rgba[..., 3]
    y, x = np.where((alpha > 0) & (alpha < config["alpha_max"]))
    if not x.size:
        return 0
    original = rgba[y, x, :3]
    edge = original.astype(np.float32) / 255
    interior = cor_interior(rgba, y, x, config)
    gap = np.abs(luminancia(edge) - luminancia(interior))
    green = excesso_verde(edge) - np.maximum(0, excesso_verde(interior))
    luma_weight = np.clip((gap - config["luminance_gap_min"]) / 0.18, 0, 1)
    green_weight = np.clip((green - config["green_excess_min"]) / 0.10, 0, 1)
    fringe_weight = 1 - alpha[y, x] / config["alpha_max"]
    weight = np.maximum(luma_weight, green_weight) * fringe_weight * config["max_strength"]
    repaired = np.rint((edge + (interior - edge) * weight[:, None]) * 255).astype(np.uint8)
    rgba[y, x, :3] = repaired
    return int(np.count_nonzero(np.any(repaired != original, axis=1)))


def corrigir_luz(rgba, mid, exposure, contrast):
    rgb = SRGB_TO_LINEAR[rgba[..., :3]]
    light = np.maximum(luminancia(rgb), LUMA_FLOOR)
    gain = np.exp2(exposure + (np.log2(light) - mid) * (contrast - 1))
    # Ganho igual nos três canais e limitador por píxel para preservar a cor nas altas luzes.
    gain = np.minimum(gain, 1 / np.maximum(rgb.max(axis=2), 1e-6))
    rgb *= gain[..., None]
    rgb = np.where(rgb <= 0.0031308, rgb * 12.92, 1.055 * rgb ** (1 / 2.4) - 0.055)
    rgba[..., :3] = np.rint(np.clip(rgb, 0, 1) * 255).astype(np.uint8)
    rgba[rgba[..., 3] == 0, :3] = 0


def preparar_pack(source, destination, spec):
    canvas, appearance = spec["canvas"], spec["appearance"]
    size, margin = (canvas["width"], canvas["height"]), canvas["minimum_margin_px"]
    tone = appearance["tone"]
    sequences = {
        folder.name: sorted(folder.glob("*.png"))
        for folder in sorted(source.iterdir()) if folder.is_dir() and folder.name != PROVENANCE_DIR
    }
    idle = [ler_quadro(path, size, margin) for path in sequences.get(tone["reference_action"], [])]
    if not idle:
        raise ValueError(f"FAIL {source}: falta a sequência de referência {tone['reference_action']}")
    reference = np.median([medir_tons(quadro, tone) for quadro in idle], axis=0)

    for metadata in source.rglob("*"):
        relative = metadata.relative_to(source)
        if metadata.is_file() and (metadata.suffix.lower() != ".png" or relative.parts[0] == PROVENANCE_DIR):
            target = destination / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            copy2(metadata, target)

    count, cleaned = 0, 0
    for action, files in sequences.items():
        if not files:
            continue
        frames = idle if action == tone["reference_action"] else [
            ler_quadro(path, size, margin) for path in files
        ]
        measured = np.array([medir_tons(quadro, tone) for quadro in frames])
        adjustments = calcular_ajustes(measured, reference, tone, action in tone["cyclic_actions"])
        action_destination = destination / action
        action_destination.mkdir(parents=True, exist_ok=True)
        for quadro, (_, mid, _), (exposure, contrast) in zip(frames, measured, adjustments):
            cleaned += limpar_halos(quadro.pixels, appearance["halo_cleanup"])
            corrigir_luz(quadro.pixels, mid, exposure, contrast)
            frame = Image.new("RGBA", size)
            frame.paste(Image.fromarray(quadro.pixels), quadro.caixa[:2])
            frame.save(action_destination / quadro.origem.name, compress_level=5)
            count += 1
    print(f"{source.name}: {count} sprites, {cleaned} píxeis de orla corrigidos", flush=True)


def validar_config_aparencia(appearance):
    if (appearance["style"] != "photographic" or not appearance["preserve_character_clothing_colors"]
            or appearance["pixelation"] or appearance["draw_outline"]):
        raise ValueError("A configuração deve pedir acabamento fotográfico com conservação de cores.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origem", type=Path)
    parser.add_argument("destino", type=Path)
    args = parser.parse_args()
    source, destination = args.origem.resolve(), args.destino.resolve()
    if not source.is_dir():
        parser.error("A pasta de origem não existe.")
    if source.is_relative_to(destination) or destination.is_relative_to(source):
        parser.error("Escolhe uma origem e um destino separados.")
    if destination.exists():
        parser.error("O destino deve ser uma pasta nova.")

    spec = json.loads(SPEC.read_text(encoding="utf-8"))
    try:
        validar_config_aparencia(spec["appearance"])
    except ValueError as error:
        parser.error(str(error))
    destination.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="sprites-fotograficos-", dir=destination.parent) as temp:
        stage = Path(temp) / "packs"
        for character in spec["characters"]:
            pack = character + "_hd"
            preparar_pack(source / pack, stage / pack, spec)
        stage.rename(destination)


if __name__ == "__main__":
    main()
