"""Cobre o membro atacante com caixas por tick no atlas de combate."""

import argparse
import csv
from collections import defaultdict
from itertools import pairwise
from pathlib import Path

import numpy as np
from PIL import Image

from afinar_normais_hd import NORMAIS, mascara_jogo
from ajustar_caixas_hd import COUNT, PACKS, read_layout
from suavizar_lutadores_hd import MOVIMENTOS
from suavizar_sintra_hd import CHAVES, SINTRA

# Nas animações que já têm pontos anatómicos, a trajectória segue exatamente
# as mesmas chaves e curva de interpolação com que o atlas foi desenhado.
GUIAS = {**MOVIMENTOS, SINTRA: CHAVES}

# Restantes normais: centro das articulações e extremidade no primeiro e
# último fotogramas ativos. Coordenadas de jogo, com x relativo à tela.
ARTICULACOES = {
    "fighter_01_hd": {
        "lp": (((78, 34), (94, 34), (108, 31)), ((78, 37), (94, 36), (107, 32))),
        "mp": (((77, 34), (94, 34), (108, 32)), ((76, 37), (94, 36), (106, 33))),
        "lk": (((66, 55), (80, 72), (88, 95), (95, 101)),
               ((67, 58), (84, 70), (80, 91), (85, 94))),
        "mk": (((70, 53), (91, 68), (103, 88), (110, 92)),
               ((69, 55), (82, 54), (79, 76), (89, 77))),
        "air_lp": (((76, 40), (93, 40), (109, 41)), ((76, 40), (93, 40), (109, 41))),
        "air_mp": (((78, 44), (91, 48), (101, 54)), ((76, 48), (91, 54), (107, 60))),
        "air_hp": (((77, 41), (87, 51), (96, 65)), ((77, 41), (87, 51), (96, 65))),
        "air_lk": (((61, 63), (83, 64), (102, 64), (108, 59)),
                   ((61, 63), (86, 64), (104, 64), (109, 59))),
        "air_mk": (((62, 66), (84, 70), (99, 79), (112, 77)),
                   ((62, 66), (84, 70), (99, 79), (112, 77))),
    },
    "fighter_02_hd": {
        "lp": (((68, 34), (81, 37), (93, 36)), ((78, 32), (90, 34), (103, 32))),
        "mp": (((65, 43), (85, 44), (103, 40)), ((68, 42), (86, 43), (102, 39))),
        "hp": (((74, 25), (84, 20), (92, 17)), ((73, 23), (84, 15), (99, 9))),
        "air_lp": (((64, 49), (77, 49), (86, 39)), ((62, 36), (76, 36), (98, 38))),
        "air_mp": (((63, 47), (75, 46), (91, 43)), ((65, 38), (79, 39), (92, 32))),
        "air_hp": (((64, 36), (79, 43), (94, 45)), ((65, 33), (83, 35), (102, 38))),
        "air_lk": (((49, 65), (70, 61), (80, 81), (91, 84)),
                   ((52, 65), (70, 65), (87, 69), (97, 61))),
        "air_mk": (((58, 65), (77, 68), (89, 87), (100, 85)),
                   ((62, 70), (84, 71), (87, 89), (98, 87))),
    },
    SINTRA: {
        "lp": (((67, 29), (86, 25), (105, 23)), ((63, 30), (72, 40), (74, 35))),
        "mp": (((70, 32), (89, 29), (108, 29)), ((66, 32), (71, 43), (73, 35))),
        "air_lp": (((71, 50), (84, 51), (100, 48)), ((68, 54), (75, 68), (79, 60))),
        "air_mp": (((64, 49), (73, 50), (75, 56)), ((62, 49), (74, 49), (75, 55))),
    },
}

# Eixos medidos no atlas de combate, do início do membro atacante à
# extremidade, em coordenadas da tela de 128 × 112. Os números são as
# poses do CSV, incluindo as duas janelas distintas do Axe Kick.
ARTICULACOES_ESPECIAIS = {
    "fighter_01_hd": {
        "anti_air_mp": {
            17: ((76, 31), (85, 32), (80, 17)), 20: ((76, 31), (85, 32), (80, 17)),
            21: ((73, 35), (77, 43), (83, 38)), 23: ((73, 35), (77, 43), (83, 38)),
        },
        "anti_air_crouch_mp": {
            13: ((82, 35), (96, 36), (92, 22)), 16: ((82, 35), (96, 36), (92, 22)),
            17: ((76, 45), (81, 57), (86, 45)),
        },
        "collarbone_breaker": {
            15: ((87, 41), (100, 49), (111, 58)), 17: ((87, 41), (100, 49), (111, 58)),
            18: ((80, 37), (83, 48), (94, 46)), 19: ((80, 37), (83, 48), (94, 46)),
        },
        "solar_plexus": {
            16: ((87, 37), (107, 38), (120, 31)), 21: ((87, 37), (107, 38), (120, 31)),
        },
        "short_uppercut": {
            17: ((83, 30), (91, 25), (97, 12)), 23: ((83, 30), (91, 25), (97, 12)),
        },
        "axe_kick": {
            10: ((59, 48), (75, 39), (92, 28), (96, 19)),
            14: ((59, 48), (75, 39), (92, 28), (96, 19)),
            20: ((52, 57), (70, 64), (90, 76), (101, 75)),
            22: ((52, 57), (70, 64), (90, 76), (101, 75)),
        },
        "whirlwind_kick": {
            16: ((59, 45), (80, 40), (105, 39), (110, 40)),
            18: ((59, 45), (80, 40), (105, 39), (110, 40)),
            19: ((57, 49), (79, 49), (65, 73), (71, 80)),
        },
    },
    "fighter_02_hd": {
        "anti_air_mp": {
            17: ((71, 33), (81, 32), (87, 26)), 18: ((71, 33), (81, 32), (87, 26)),
            19: ((66, 33), (81, 24), (93, 19)), 23: ((66, 35), (82, 27), (93, 21)),
        },
        "anti_air_crouch_mp": {
            13: ((70, 40), (80, 39), (88, 32)), 14: ((70, 40), (80, 39), (88, 32)),
            15: ((69, 28), (81, 21), (91, 10)), 17: ((69, 28), (81, 21), (91, 10)),
        },
        "collarbone_breaker": {
            15: ((76, 43), (94, 40), (107, 32)), 17: ((77, 41), (96, 39), (111, 33)),
            19: ((76, 42), (95, 40), (108, 33)),
        },
        "solar_plexus": {
            16: ((69, 62), (83, 69), (97, 73)), 18: ((67, 62), (84, 69), (100, 72)),
            21: ((71, 58), (85, 63), (97, 66)),
        },
        "short_uppercut": {
            17: ((70, 39), (78, 40), (82, 30)), 20: ((70, 35), (82, 34), (84, 20)),
            23: ((68, 33), (79, 27), (84, 15)),
        },
        "axe_kick": {
            10: ((61, 60), (80, 55), (99, 47), (101, 39)),
            12: ((62, 61), (81, 48), (99, 37), (99, 29)),
            13: ((72, 59), (83, 42), (94, 22), (92, 14)),
            14: ((72, 59), (83, 42), (94, 22), (92, 14)),
            20: ((60, 60), (80, 51), (98, 43), (96, 34)),
            21: ((60, 60), (80, 51), (98, 43), (96, 34)),
            22: ((57, 63), (75, 72), (92, 78), (96, 70)),
        },
        "whirlwind_kick": {
            16: ((63, 86), (75, 87), (88, 85), (96, 86)),
            17: ((62, 87), (76, 78), (90, 79), (96, 82)),
            18: ((62, 87), (76, 78), (90, 79), (96, 82)),
            19: ((64, 82), (74, 69), (90, 60), (97, 58)),
        },
    },
    SINTRA: {
        "anti_air_mp": {
            9: ((51, 33), (58, 26), (58, 14)), 10: ((51, 33), (58, 26), (58, 14)),
            11: ((46, 31), (48, 42), (53, 45)),
        },
        "anti_air_crouch_mp": {
            9: ((62, 43), (75, 43), (68, 33)), 10: ((62, 43), (75, 43), (68, 33)),
            11: ((58, 54), (63, 63), (66, 54)),
        },
        "collarbone_breaker": {
            9: ((66, 43), (74, 55), (90, 61)), 11: ((66, 43), (74, 55), (90, 61)),
        },
        "solar_plexus": {
            9: ((75, 35), (95, 34), (110, 30)), 11: ((75, 35), (95, 34), (110, 30)),
        },
        "short_uppercut": {
            9: ((63, 29), (74, 22), (84, 9)), 10: ((63, 29), (74, 22), (84, 9)),
            11: ((64, 34), (66, 44), (72, 38)),
        },
        "axe_kick": {
            9: ((49, 57), (56, 41), (70, 25), (70, 14)),
            10: ((49, 57), (56, 41), (70, 25), (70, 14)),
            11: ((53, 57), (65, 37), (77, 54), (86, 55)),
            15: ((49, 58), (68, 60), (90, 62), (101, 59)),
            16: ((49, 58), (68, 60), (90, 62), (101, 59)),
        },
        "whirlwind_kick": {
            10: ((58, 49), (77, 45), (101, 41), (110, 40)),
            11: ((58, 49), (77, 45), (101, 41), (110, 40)),
            12: ((46, 60), (63, 55), (53, 72), (58, 80)),
        },
    },
}


def seguir_chaves(chaves, tick):
    inicio, fim = next((a, b) for a, b in zip(chaves, chaves[1:]) if a[0] <= tick <= b[0])
    t = (tick - inicio[0]) / (fim[0] - inicio[0])
    t = t * t * (3 - 2 * t)
    return np.asarray(inicio[2]) * (1 - t) + np.asarray(fim[2]) * t


def eixo_membro(pack, acao, tick, ativos):
    braco = acao.endswith("p")
    guiada = GUIAS[pack].get(acao)
    if guiada is not None:
        pontos = seguir_chaves(guiada, tick)
        return pontos[[3, 6, 7] if braco else [8, 12, 13, 14]]
    primeiro, ultimo = ativos[0], ativos[-1]
    t = (tick - primeiro) / max(1, ultimo - primeiro)
    a, b = map(np.asarray, ARTICULACOES[pack][acao])
    return a * (1 - t) + b * t


def eixo_especial(pack, acao, pose):
    chaves = ARTICULACOES_ESPECIAIS[pack][acao]
    if pose in chaves:
        return np.asarray(chaves[pose])
    for (inicio, antes), (fim, depois) in pairwise(chaves.items()):
        if inicio < pose < fim:
            t = (pose - inicio) / (fim - inicio)
            return np.asarray(antes) * (1 - t) + np.asarray(depois) * t
    raise ValueError(f"Falta uma guia para {pack}/{acao}/{pose}")


def distancia_contacto(caixa, ponta):
    x, y, largura, altura = caixa
    return (x + 32 + largura / 2 - ponta[0]) ** 2 + (y + altura / 2 - ponta[1]) ** 2


Y, X = np.mgrid[:112, :128]


def recortar_membro(mascara, eixo, raios):
    """Une as articulações com faixas de largura variável e recorta pela silhueta."""
    volume = np.zeros_like(mascara)
    for i, ((ax, ay), (bx, by), raio_a, raio_b) in enumerate(zip(eixo, eixo[1:], raios, raios[1:])):
        dx, dy = bx - ax, by - ay
        comprimento = max(1, np.hypot(dx, dy))
        ao_longo = ((X - ax) * dx + (Y - ay) * dy) / comprimento
        t = np.clip(ao_longo / comprimento, 0, 1)
        distancia = (X - ax - t * dx) ** 2 + (Y - ay - t * dy) ** 2
        faixa = distancia <= (raio_a * (1 - t) + raio_b * t) ** 2
        if i == 0:
            # Recorta a faixa junto ao ombro/anca para não estender o golpe
            # atrás da articulação e para dentro da cabeça ou do tronco.
            faixa &= ao_longo >= -1
        volume |= faixa
    return volume & mascara


def retangulos(membro, braco):
    """Fatias estreitas evitam caixas vazias entre um membro inclinado e o corpo."""
    ys, xs = np.where(membro)
    if not xs.size:
        return
    # Usa o eixo dominante para evitar pilhas de caixas no mesmo segmento.
    vertical = np.ptp(ys) > np.ptp(xs)
    fatias = membro if vertical else membro.T
    usadas = np.flatnonzero(fatias.any(axis=1))
    passo = 5 if braco else 6
    for inicio in range(int(usadas[0]), int(usadas[-1]) + 1, passo):
        faixa = fatias[inicio:inicio + passo]
        colunas = np.flatnonzero(faixa.any(axis=0))
        for grupo in np.split(colunas, np.flatnonzero(np.diff(colunas) > 2) + 1):
            if not grupo.size:
                continue
            a, b = int(grupo[0]), int(grupo[-1]) + 1
            linhas = np.flatnonzero(faixa[:, a:b].any(axis=1))
            c, d = inicio + int(linhas[0]), inicio + int(linhas[-1]) + 1
            x, y, direita, fundo = (a, c, b, d) if vertical else (c, a, d, b)
            # Uma unidade de margem liga as caixas nas dobras e deixa tocar
            # o contorno da imagem sem abrir uma fenda entre as fatias.
            x, y = max(0, x - 1), max(0, y - 1)
            yield x - 32, y, min(128, direita + 1) - x, min(112, fundo + 1) - y


def ampliar(pack, origem, destino, especiais=False):
    pasta = origem / "poses-diretas" / pack
    layout = read_layout(pasta)
    acoes = ARTICULACOES_ESPECIAIS[pack] if especiais else NORMAIS
    with (origem / pack / "combate-hd.csv").open(encoding="utf-8") as stream:
        linhas = list(csv.reader(stream, delimiter=";"))
    ativos = defaultdict(list)
    quantidade_poses = defaultdict(int)
    for linha in linhas:
        if len(linha) != 12 or (acao := linha[0].lower()) not in acoes:
            continue
        pose = int(linha[1])
        quantidade_poses[acao] = max(pose, quantidade_poses[acao])
        if linha[3] == "HIT":
            ativos[acao].append(pose - 1)
    alfas = {}
    for acao in acoes:
        with Image.open(pasta / f"{acao}.png") as atlas:
            alfas[acao] = atlas.getchannel("A")
    vistos = set()
    saida = destino / pack
    saida.mkdir(parents=True, exist_ok=True)
    with (saida / "combate-hd.csv").open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream, delimiter=";", lineterminator="\n")
        for linha in linhas:
            acao = linha[0].lower() if linha else ""
            if len(linha) != 12 or linha[3] != "HIT" or acao not in acoes:
                writer.writerow(linha)
                continue
            tick = int(linha[1]) - 1
            grupo = acao, tick, linha[4]
            if grupo in vistos:
                continue
            vistos.add(grupo)
            braco = acao not in ("axe_kick", "whirlwind_kick") if especiais else acao.endswith("p")
            raios = (6, 5.5, 5) if braco else (9, 8, 5.5, 5)
            grelha = layout[acao]
            quadros_atlas = grelha[4] if len(grelha) == 6 else COUNT
            quadro = tick * quadros_atlas // quantidade_poses[acao]
            mascara = mascara_jogo(alfas[acao], grelha, quadro)
            eixo = eixo_especial(pack, acao, tick + 1) if especiais else eixo_membro(pack, acao, tick, ativos[acao])
            membro = recortar_membro(mascara, eixo, raios)
            rects = list(retangulos(membro, braco))
            if len(rects) < 2:
                raise ValueError(f"Falta cobertura do membro em {pack}/{acao}/{tick + 1}")
            if especiais:
                # O primeiro retângulo assinala a saída do golpe no jogo.
                rects.sort(key=lambda rect: distancia_contacto(rect, eixo[-1]))
            else:
                writer.writerow(linha)
            # As caixas de uma pose conservam o identificador, dano e stun do contacto.
            writer.writerows([*linha[:5], *area, *linha[9:]] for area in rects)
    print(f"{pack}: {len(vistos)} fotogramas ativos com cobertura do membro")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--origem", type=Path, default=PACKS)
    parser.add_argument("--especiais", action="store_true", help="Refaz anti-airs e golpes direcionais.")
    args = parser.parse_args()
    if args.destino.resolve() == args.origem.resolve():
        parser.error("A origem e o destino têm de ser diferentes.")
    for lutador in GUIAS:
        ampliar(lutador, args.origem, args.destino, args.especiais)
