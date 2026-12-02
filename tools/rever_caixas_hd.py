"""Monta uma folha de revisão do primeiro impacto dos normais de cada lutador."""

import argparse
import csv
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from ajustar_caixas_hd import COUNT, PACK_NAMES, PACKS, extrair_pose, read_layout

NORMAIS = [prefix + name for prefix in ("", "crouch_", "air_")
           for name in ("lp", "mp", "hp", "lk", "mk", "hk")]


def folha(pack, origem, destino, dados_origem=None):
    pasta = origem / "poses-diretas" / pack
    layout = read_layout(pasta)
    dados = {}
    with ((dados_origem or origem) / pack / "combate-hd.csv").open(encoding="utf-8") as stream:
        for acao, pose, _, tipo, _, *valores in csv.reader(
                (linha for linha in stream if not linha.startswith("#")), delimiter=";"):
            frames = dados.setdefault(acao.lower(), {})
            caixas = frames.setdefault(int(pose) - 1, [])
            if tipo == "HIT":
                caixas.append(tuple(map(int, valores[:4])))

    largura, altura, escala = 256, 244, 2
    pagina = Image.new("RGB", (largura * 6, altura * 3), "#191c23")
    desenho = ImageDraw.Draw(pagina)
    fonte = ImageFont.load_default(size=14)
    for i, acao in enumerate(NORMAIS):
        frames = dados[acao]
        impacto, caixas = next((pose, caixas) for pose, caixas in frames.items() if caixas)
        grelha = layout[acao]
        slot = impacto if len(grelha) > 4 else impacto * COUNT // len(frames)
        with Image.open(pasta / f"{acao}.png") as atlas:
            imagem = extrair_pose(atlas, grelha, slot)
        imagem = imagem.resize((128 * escala, 112 * escala), Image.Resampling.LANCZOS)
        px, py = i % 6 * largura, i // 6 * altura
        desenho.text((px + 5, py + 2), acao, font=fonte, fill="white")
        py += 20
        pagina.paste(imagem, (px, py), imagem)
        for x in range(0, 128, 16):
            desenho.line((px + x * escala, py, px + x * escala, py + 223), fill="#626877")
            desenho.text((px + x * escala + 1, py), str(x - 32), fill="#cad0d9")
        for y in range(16, 112, 16):
            desenho.line((px, py + y * escala, px + 255, py + y * escala), fill="#626877")
            desenho.text((px + 2, py + y * escala + 1), str(y), fill="#cad0d9")
        for x, y, w, h in caixas:
            x = px + (x + 32) * escala
            y = py + y * escala
            desenho.rectangle((x, y, x + w * escala - 1, y + h * escala - 1), outline="#ff5353", width=2)
    pagina.save(destino / f"{pack}.png")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--origem", type=Path, default=PACKS)
    parser.add_argument("--dados", type=Path, help="Raiz dos CSVs, quando estão separados dos atlas.")
    parser.add_argument("--packs", nargs="+", choices=PACK_NAMES, default=PACK_NAMES)
    args = parser.parse_args()
    args.destino.mkdir(parents=True, exist_ok=True)
    for pack in args.packs:
        folha(pack, args.origem, args.destino, args.dados)
