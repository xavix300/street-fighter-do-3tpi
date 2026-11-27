"""Extract native-resolution key poses without cutting limbs at grid lines."""
import argparse
from pathlib import Path

import cv2
import numpy as np
from PIL import Image


SHEETS = Path(__file__).with_name("sheets")
OUTPUT = SHEETS.parents[2] / "target/f2-recortes"
SHORT = {
    "air_hk": 12, "air_hp": 12, "air_lk": 12, "air_lp": 12, "air_mp": 12,
    "anti_air_crouch_mp": 12, "crouch_hp": 12, "crouch_mk": 12,
    "crouch_mp": 12, "short_uppercut": 12, "hit": 11, "knockout": 10,
}
LONG = {
    "air_mk", "anti_air_mp", "axe_kick", "celebration", "collarbone_breaker",
    "crouch_hk", "hk", "mp", "solar_plexus", "stance", "taunt", "victory",
    "whirlwind_kick",
}


def extract(name, count, columns, rows, output):
    rgba = np.array(Image.open(SHEETS / f"{name}.png").convert("RGBA"))
    height, width = rgba.shape[:2]
    rgb = rgba[:, :, :3].astype(np.int16)
    red, green, blue = rgb.transpose(2, 0, 1)
    # Remove coloured fringe from the generated cutouts before finding bodies.
    fringe = ((red > 110) & (red > 1.8 * green) & (red > 1.8 * blue)
              | (np.minimum(red, green) > 125) & (blue < .45 * np.minimum(red, green)))
    alpha = rgba[:, :, 3]
    alpha[fringe | (rgb.min(2) > 247)] = 0
    _, labels, stats, centers = cv2.connectedComponentsWithStats((alpha > 70).astype("uint8"))
    cells = {}
    crosses = 0
    for label in range(1, len(stats)):
        x, y, w, h, area = stats[label]
        if area < 700:
            continue
        cx, cy = centers[label]
        col, row = int(cx * columns / width), int(cy * rows / height)
        idx = row * columns + col
        if idx in cells:
            raise ValueError(f"{name}: two silhouettes assigned to cell {idx+1}")
        # Grid coordinates identify the pose; the connected alpha determines its bounds.
        crosses += (x < round(col*width/columns) or x+w > round((col+1)*width/columns)
                    or y < round(row*height/rows) or y+h > round((row+1)*height/rows))
        xs = slice(max(0, x-2), min(width, x+w+2))
        ys = slice(max(0, y-2), min(height, y+h+2))
        tile = rgba[ys, xs].copy()
        connected = cv2.dilate((labels[ys, xs] == label).astype("uint8"), np.ones((3, 3), np.uint8))
        tile[:, :, 3] *= connected
        cells[idx] = Image.fromarray(tile)
    if set(cells) != set(range(count)):
        raise ValueError(f"{name}: unexpected cells {sorted(cells)} for {count} poses")
    folder = output / name
    folder.mkdir(parents=True, exist_ok=True)
    for idx, tile in cells.items():
        tile.crop(tile.getbbox()).save(folder / f"{name}_{idx+1:03}.png")
    return crosses


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--destino", type=Path, default=OUTPUT)
    output = parser.parse_args().destino
    total = sum(extract(name, count, 5 if name == "knockout" else 4,
                        2 if name == "knockout" else 3, output) for name, count in SHORT.items())
    total += sum(extract(name, 24, 6, 4, output) for name in sorted(LONG))
    print(f"453 poses. {total} silhouettes cross the original grid lines.")
