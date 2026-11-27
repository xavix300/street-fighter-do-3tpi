"""Gera duas poses fotográficas de ligação dentro da preparação dos ataques."""

import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
import csv
from functools import lru_cache
from hashlib import blake2b
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from preparar_ataques_30 import coherent_flow, inverse_map, motion_inputs, remap

ROOT = Path(__file__).resolve().parents[1]
PACKS = ROOT / "src/main/resources/assets/textures/fighters"
SIZE = (384, 336)
TICKS = 2
LIGHT_CHAIN = {"lp", "crouch_lp", "crouch_lk"}
LIGHT = LIGHT_CHAIN | {"lk"}
JUMPS = ("jump", "jump_side")


def read_timeline(pack):
    actions = defaultdict(dict)
    with (pack / "combate.csv").open(encoding="utf8", newline="") as stream:
        for row in csv.reader(stream, delimiter=";"):
            if not row or row[0].startswith("#"):
                continue
            action, index, duration = row[0].lower(), int(row[1]) - 1, int(row[2])
            ticks, hit = actions[action].get(index, (duration, False))
            if ticks != duration:
                raise ValueError(f"Duração divergente: {pack.name}/{action}/{index}")
            actions[action][index] = (duration, hit or row[3] == "HIT")
    return {action: [poses[i] for i in range(len(poses))] for action, poses in actions.items()}


def to_pose(timeline, tick):
    for i, (duration, _) in enumerate(timeline):
        if tick < duration:
            return i
        tick -= duration
    return len(timeline) - 1


def startup_ticks(frames):
    elapsed = 0
    for duration, hit in frames:
        if hit:
            break
        elapsed += duration
    return elapsed


def routes(actions):
    attacks = {action for action, frames in actions.items() if any(hit for _, hit in frames)}
    grounded = sorted(a for a in attacks if not a.startswith("air_"))
    aerial = sorted(attacks - set(grounded))
    light = sorted(LIGHT.intersection(grounded))
    for source in grounded:
        for target in grounded:
            yield source, len(actions[source]) - 1, target
        if source in LIGHT_CHAIN:
            elapsed = 0
            for duration, hit in actions[source]:
                if hit:
                    # A regra do combate abre seis ticks para o cancelamento leve após contacto.
                    for tick in range(elapsed, elapsed + duration + 6):
                        for target in light:
                            yield source, to_pose(actions[source], tick), target
                elapsed += duration
    for source in JUMPS:
        for i in range(len(actions[source])):
            for target in aerial:
                yield source, i, target


def motion_field(first, second, rgba_first, rgba_second):
    # Estima o movimento a meia resolução e usa os píxeis originais no recorte final.
    height, width = first.shape
    small = (max(16, width // 2), max(16, height // 2))
    ratio = np.array([width / small[0], height / small[1]], np.float32)
    estimator = cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_FAST)
    a, b = (cv2.resize(gray, small, interpolation=cv2.INTER_AREA) for gray in (first, second))
    flow_a, flow_b = estimator.calc(a, b, None), estimator.calc(b, a, None)
    grid = np.stack(np.meshgrid(np.arange(width), np.arange(height)), axis=-1).astype(np.float32)
    flow_a, flow_b = (cv2.resize(flow, (width, height)) * ratio for flow in (flow_a, flow_b))
    return (grid, coherent_flow(flow_a, flow_b, rgba_first[..., 3], grid),
            coherent_flow(flow_b, flow_a, rgba_second[..., 3], grid))


def centro_tronco(image, bounds):
    left, top, right, bottom = bounds
    torso = np.asarray(image.getchannel("A"))[round(top + .18 * (bottom-top)):round(top + .55 * (bottom-top))]
    _, xs = np.where(torso > 150)
    return float(np.median(xs)) if xs.size else (left + right) / 2


def mapa_corpo(grid, origin, between):
    source_x, source_top, source_head, source_bottom = origin
    mid_x, mid_top, mid_head, mid_bottom = between
    result = grid.copy()
    result[..., 0] += source_x - mid_x
    result[..., 1] = np.interp(grid[..., 1], (mid_top, mid_head, mid_bottom),
                               (source_top, source_head, source_bottom))
    above, below = grid[..., 1] < mid_top, grid[..., 1] > mid_bottom
    result[..., 1][above] = grid[..., 1][above] + source_top - mid_top
    result[..., 1][below] = grid[..., 1][below] + source_bottom - mid_bottom
    return result


def desenhar(a, b, grounded, crouching):
    bounds_a, bounds_b = a.getbbox(), b.getbbox()
    left, top = (max(0, min(bounds_a[k], bounds_b[k]) - 12) for k in (0, 1))
    right = min(SIZE[0], max(bounds_a[2], bounds_b[2]) + 12)
    bottom = min(SIZE[1], max(bounds_a[3], bounds_b[3]) + 12)
    box = (left, top, right, bottom)
    rgba_a, gray_a = motion_inputs(a.crop(box))
    rgba_b, gray_b = motion_inputs(b.crop(box))
    grid, forward, reverse = motion_field(gray_a, gray_b, rgba_a, rgba_b)
    head = .16 * min(bounds_a[3]-bounds_a[1], bounds_b[3]-bounds_b[1])
    body_a = np.array((centro_tronco(a, bounds_a)-left, bounds_a[1]-top,
                       bounds_a[1]-top+head, bounds_a[3]-top))
    body_b = np.array((centro_tronco(b, bounds_b)-left, bounds_b[1]-top,
                       bounds_b[1]-top+head, bounds_b[3]-top))
    # O fluxo local é fiável em poses próximas. Em alterações grandes, guia o
    # tronco e a cabeça entre as duas posições, com os apoios na base do corpo.
    gap = max(abs(body_a[0]-body_b[0])/38, abs(body_a[1]-body_b[1])/40)
    weight = np.float32(np.clip(gap - .2, 0, 1))
    # A entrada agachada chega cedo à pose baixa, antes de avançar o ataque.
    times = (0.67, 0.86) if crouching and bounds_b[1] - bounds_a[1] > 24 else (1/3, 2/3)
    tiles = []
    for t in times:
        map_a = inverse_map(grid, forward, t)
        map_b = inverse_map(grid, reverse, 1 - t)
        if weight:
            between = (1-t)*body_a + t*body_b
            map_a = (1-weight)*map_a + weight*mapa_corpo(grid, body_a, between)
            map_b = (1-weight)*map_b + weight*mapa_corpo(grid, body_b, between)
        x = remap(rgba_a, map_a)
        y = remap(rgba_b, map_b)
        nearest = x if t < 0.5 else y
        agreement = np.clip(1 - np.abs(x - y).max(axis=2, keepdims=True) / 48, 0, 1)
        rgba = nearest + agreement * ((1 - t) * x + t * y - nearest)
        rgba[..., :3] *= 255 / np.maximum(1, rgba[..., 3:4])
        rgba[rgba[..., 3] < 2] = 0
        image = Image.fromarray(rgba.round().clip(0, 255).astype(np.uint8))
        canvas = Image.new("RGBA", SIZE)
        silhouette = image.getbbox()
        if silhouette is None:
            raise ValueError("Transição vazia.")
        # Mantém o apoio interpolado no chão e conserva a posição X da silhueta.
        offset = round((1-t)*bounds_a[3] + t*bounds_b[3]) - (top + silhouette[3]) if grounded else 0
        canvas.paste(image, (left, top + offset))
        tiles.append(canvas)
    return tiles


def gerar_pack(pack, dest, workers):
    actions = read_timeline(pack)
    drawings = {}

    @lru_cache(maxsize=None)
    def pose(action, index):
        path = pack / action / f"{action}_{index + 1:03}.png"
        with Image.open(path) as image:
            frame = image.convert("RGBA").resize(SIZE, Image.Resampling.LANCZOS)
        key = blake2b(frame.tobytes(), digest_size=12).hexdigest()
        drawings.setdefault(key, frame)
        return key

    mappings, jobs = [], {}
    for source, index, target in sorted(set(routes(actions))):
        if startup_ticks(actions[target]) <= TICKS:
            continue
        a, b = pose(source, index), pose(target, to_pose(actions[target], TICKS))
        if a == b:
            continue
        grounded = not target.startswith("air_")
        crouching = target.startswith("crouch_") or target == "anti_air_crouch_mp"
        key = (a, b, grounded, crouching)
        clip = jobs.setdefault(key, f"{len(jobs) + 1:04d}")
        mappings.append((source.upper(), index, target.upper(), clip))

    dest.mkdir(parents=True, exist_ok=False)

    def write(job):
        (a, b, grounded, crouching), clip = job
        frames = desenhar(drawings[a], drawings[b], grounded, crouching)
        boxes = [frame.getbbox() for frame in frames]
        left, top = min(q[0] for q in boxes), min(q[1] for q in boxes)
        right, bottom = max(q[2] for q in boxes), max(q[3] for q in boxes)
        width, height = right - left, bottom - top
        strip = Image.new("RGBA", (width, TICKS * height))
        for i, frame in enumerate(frames):
            strip.paste(frame.crop((left, top, right, bottom)), (0, i * height))
        strip.save(dest / f"{clip}.png", compress_level=3)
        return clip, (left, top)

    with ThreadPoolExecutor(max_workers=workers) as executor:
        positions = dict(executor.map(write, jobs.items()))
    with (dest / "transicoes.csv").open("w", encoding="utf8", newline="") as stream:
        stream.write("# origem;pose;destino;clip;x;y\n")
        writer = csv.writer(stream, delimiter=";", lineterminator="\n")
        for source, index, target, clip in mappings:
            writer.writerow((source, index, target, clip, *positions[clip]))
    print(f"{pack.name}: {len(mappings)} ligações, {len(jobs)} tiras de {TICKS} poses", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--origem", type=Path, default=PACKS)
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    cv2.setNumThreads(1)
    for key in ("fighter_01_hd", "fighter_02_hd"):
        gerar_pack(args.origem / key, args.destino / key, args.workers)
