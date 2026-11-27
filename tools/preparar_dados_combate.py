"""Gera as durações e caixas de combate a partir dos sprites HD de cada lutador."""
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TEXTURES = ROOT / "src/main/resources/assets/textures/fighters"

# Each contact follows the leading hand or foot between two inspected poses.
# Coordinates are vertical positions on a 112-unit sprite, measured from the top.
# Each entry specifies damage, extra animation ticks and contact windows
# (first pose, last pose, starting height, ending height).
FIGHTER_02 = {
    "lp": (300, 0, [(13,17,42,40)]), "mp": (600, 6, [(15,18,51,39)]),
    "hp": (800,12, [(11,17,27,15)]), "lk": (300, 2, [(12,18,65,51)]),
    "mk": (700, 6, [(11,17,52,45)]), "hk": (900,12, [(12,17,62,31)]),
    "crouch_lp": (300,0, [(12,17,60,57)]), "crouch_mp": (600,5, [(12,19,59,57)]),
    "crouch_hp": (800,10, [(12,18,29,18)]), "crouch_lk": (200,1, [(8,15,100,91)]),
    "crouch_mk": (500,6, [(15,21,90,85)]), "crouch_hk": (900,10, [(12,17,84,86)]),
    "air_lp": (300,0, [(15,21,54,49)]), "air_mp": (700,0, [(16,21,55,44)]),
    "air_hp": (800,2, [(16,21,49,44)]), "air_lk": (300,0, [(17,21,89,73)]),
    "air_mk": (500,1, [(18,21,86,78)]), "air_hk": (800,2, [(16,21,72,43)]),
    "anti_air_mp": (600,5, [(15,21,50,31)]),
    "anti_air_crouch_mp": (600,5, [(11,18,49,19)]),
    "collarbone_breaker": (600,11, [(15,19,46,33)]),
    "solar_plexus": (800,10, [(16,20,69,69)]),
    "short_uppercut": (800,5, [(15,21,38,15)]),
    "axe_kick": (400,12, [(11,14,62,17),(17,20,45,93)]),
    "whirlwind_kick": (800,11, [(12,17,98,77)]),
}

# Durations for the original photography, with longer holds where fewer poses exist.
FIGHTER_01 = {
    "lp": (300,36, [(16,23,35,35)]), "mp": (600,33, [(6,10,32,36)]),
    "hp": (800,40, [(10,12,52,55)]), "lk": (300,31, [(4,4,84,84)]),
    "mk": (700,36, [(4,4,76,76)]), "hk": (900,39, [(6,8,59,68)]),
    "crouch_lp": (300,31, [(4,4,62,62)]), "crouch_mp": (600,35, [(4,4,61,61)]),
    "crouch_hp": (800,40, [(4,4,59,59)]), "crouch_lk": (200,31, [(4,4,89,89)]),
    "crouch_mk": (500,37, [(4,4,88,88)]), "crouch_hk": (900,40, [(4,4,83,83)]),
    "air_lp": (300,24, [(3,4,35,35)]), "air_mp": (700,29, [(3,4,51,51)]),
    "air_hp": (800,30, [(3,4,61,61)]), "air_lk": (300,25, [(3,4,59,59)]),
    "air_mk": (500,27, [(3,4,80,80)]), "air_hk": (800,30, [(3,4,56,56)]),
    "anti_air_mp": (600,34, [(3,4,34,35)]),
    "anti_air_crouch_mp": (600,35, [(4,4,62,62)]),
    "collarbone_breaker": (600,38, [(7,11,32,36)]),
    "solar_plexus": (800,41, [(10,12,52,55)]),
    "short_uppercut": (800,38, [(3,4,28,34)]),
    "axe_kick": (400,43, [(4,5,53,49),(7,8,65,75)]),
    "whirlwind_kick": (800,40, [(6,8,59,68)]),
}

def geometry(file):
    with Image.open(file) as image:
        y,x = np.where(np.asarray(image.getchannel("A")) >= 100)
    return x/4-32, y/4   # Same origin and scale as VistaLutador's ImageView.

def body_boxes(x,y):
    top,bottom = y.min(), y.max()+0.25
    levels = np.interp([0,.24,.62,1],[0,1],[top,bottom])
    for name,a,b in zip(("cabeca","tronco","pernas"),levels,levels[1:]):
        xs = x[(y>=a)&(y<b)]
        left,right = np.percentile(xs,[10,90])
        yield "HURT",name,(left,a,right-left,b-a),0,0,0
    yield "PUSH","corpo",(22,levels[1],20,bottom-levels[1]),0,0,0

def strike(x,y,i,start,end,y0,y1):
    center = np.interp(i,[start,end],[y0,y1])
    band = np.abs(y-center) < 21
    if not band.any():
        raise ValueError(f"Contact guide outside pose {i}")
    tip = np.percentile(x[band],99.5)
    tip_y = np.median(y[band & (x >= tip-3)])
    return tip-8,tip_y-4,9,8

def ticks(action,i,count,duration):
    if duration:
        total = max(count,duration)
        return i*total//count - (i-1)*total//count
    if action in ("walk_forward","walk_backward"): return 32*i//count - 32*(i-1)//count
    if action == "hit": return 2
    if action in ("crouch","low_block","block","jump","jump_side"): return 1
    return 4

def prepare(folder, attacks, duration_offset):
    lines = ["# acao;pose;ticks;tipo;id;x;y;largura;altura;dano;hitStun;blockStun"]
    for sequence in sorted(p for p in folder.iterdir() if p.is_dir()):
        action = sequence.name
        files = sorted(sequence.glob("*.png"))
        damage,timing,windows = attacks.get(action,(0,0,[]))
        if windows and not all(1 < start <= end < len(files) for start,end,*_ in windows):
            raise ValueError(f"{action}: contacto sem pose")
        duration = timing + duration_offset if windows else 0
        for i,file in enumerate(files,1):
            x,y = geometry(file)
            boxes = list(body_boxes(x,y))
            for group,(start,end,y0,y1) in enumerate(windows,1):
                if start<=i<=end:
                    area = strike(x,y,i,start,end,y0,y1)
                    stun = 13 + max(0, duration-30)
                    boxes.append(("HIT",f"golpe-{group}",area,damage,stun,stun-5))
            for kind,name,area,dmg,stun,block in boxes:
                row = (action.upper(),i,ticks(action,i,len(files),duration),kind,name,*map(round,area),dmg,stun,block)
                lines.append(";".join(map(str,row)))
    (folder/"combate.csv").write_text("\n".join(lines)+"\n",encoding="utf-8")

if __name__ == "__main__":
    prepare(TEXTURES/"fighter_01_hd",FIGHTER_01,0)
    prepare(TEXTURES/"fighter_02_hd",FIGHTER_02,30)
