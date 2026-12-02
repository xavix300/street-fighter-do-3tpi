"""Prepara normais, agachamento e caixas a um fotograma por tick de combate."""

import argparse
import csv
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from ajustar_caixas_hd import (
    CONTACTS, PACKS, PACK_NAMES, box_for_contact, extrair_pose, hurtboxes,
    pushboxes, read_frames, read_layout, ritmo_de_ataque,
)
from compilar_animacoes_hd import COLUMNS, COUNT, SIZE, bounds, silhouette
from preparar_ataques_30 import inbetweens

NORMAIS = tuple(prefixo + golpe for prefixo in ("", "crouch_", "air_")
                for golpe in ("lp", "mp", "hp", "lk", "mk", "hk"))
POSTURAS = ("crouch", "low_block")
ACOES = (*POSTURAS, *NORMAIS)
CHAO, CENTRO, ALTURA_AGACHADO, DENSIDADE = 432, 256, 296, 3

# Coordenadas locais do punho ou do pé no primeiro contacto, antes de baixar a pose.
# Valores revistos nas folhas de comparação da versão de origem.
CONTACTOS_REVISTOS = {
    ("fighter_01_hd", "crouch_lk"): (84, 89),
    ("fighter_02_hd", "lk"): (67, 52),
    ("fighter_02_hd", "crouch_lk"): (72, 99),
    ("fighter_02_hd", "crouch_mk"): (62, 79),
    ("fighter_02_hd", "crouch_hk"): (58, 87),
    ("fighter_02_hd", "air_mk"): (65, 91),
    ("sintra", "crouch_lp"): (63, 56),
    ("sintra", "crouch_mp"): (76, 51),
    ("sintra", "crouch_hp"): (60, 17),
    ("sintra", "crouch_hk"): (88, 94),
    ("sintra", "air_lk"): (72, 55),
}


def ler_atlas(pasta, layout, acao):
    grelha = layout[acao]
    quantidade = grelha[4] if len(grelha) > 4 else COUNT
    with Image.open(pasta / f"{acao}.png") as atlas:
        return [extrair_pose(atlas, grelha, i) for i in range(quantidade)]


def topo(pose):
    mascara = silhouette(pose)
    return int(np.flatnonzero(mascara.sum(axis=1) >= 6)[0])


def limitar_altura(pose, escala):
    if escala >= 1:
        return pose
    pequena = pose.resize(tuple(round(lado * escala) for lado in SIZE), Image.Resampling.LANCZOS)
    resultado = Image.new("RGBA", SIZE)
    resultado.paste(pequena, (round(CENTRO * (1 - escala)), round(CHAO * (1 - escala))))
    return resultado


def baixar_ataque(poses):
    limites = [min(1, ALTURA_AGACHADO / (CHAO - topo(pose))) for pose in poses]
    escalas = [min(limites[j] + .075 * abs(i - j) for j in range(len(poses)))
               for i in range(len(poses))]
    return [limitar_altura(pose, escala) for pose, escala in zip(poses, escalas, strict=True)], escalas


def limpar_transicao(pose, areas):
    mascara = silhouette(pose)
    area = np.count_nonzero(mascara)
    if not .82 * min(areas) <= area <= 1.18 * max(areas):
        return None
    _, rotulos, partes, _ = cv2.connectedComponentsWithStats(mascara)
    corpo = 1 + np.argmax(partes[1:, cv2.CC_STAT_AREA])
    if partes[corpo, cv2.CC_STAT_AREA] < .90 * area:
        return None
    componentes = cv2.dilate(np.uint8(rotulos == corpo), np.ones((5, 5), dtype=np.uint8))
    limpa = np.array(pose)
    limpa[componentes == 0] = 0
    return Image.fromarray(limpa)


def transicao(a, b, intervalo):
    caixa = bounds((a, b), margin=20)
    a, b = a.crop(caixa), b.crop(caixa)
    areas = [np.count_nonzero(silhouette(pose)) for pose in (a, b)]
    resultado = []
    for imagem in inbetweens(a, b, intervalo, baseline=None):
        imagem = limpar_transicao(imagem, areas)
        if imagem is None:
            return []
        pose = Image.new("RGBA", SIZE)
        pose.paste(imagem, caixa[:2])
        resultado.append(pose)
    return resultado


def continuidade(a, b):
    return np.count_nonzero(a & b) / np.count_nonzero(a | b)


def ligar_postura(poses, limite):
    """Distribui a troca entre a postura sustentada e a preparação do golpe."""
    melhor = poses
    ganho = 0
    for distancia in range(2, min(6, limite) + 1):
        novas = transicao(poses[0], poses[distancia], distancia)
        if not novas:
            continue
        atual = [*map(silhouette, poses[:distancia + 1])]
        candidato = [atual[0], *map(silhouette, novas), atual[-1]]
        minimo_atual = min(continuidade(a, b) for a, b in zip(atual, atual[1:]))
        minimo_novo = min(continuidade(a, b) for a, b in zip(candidato, candidato[1:]))
        if minimo_novo - minimo_atual > ganho:
            ganho = minimo_novo - minimo_atual
            melhor = [poses[0], *novas, *poses[distancia:]]
    return melhor


def suavizar(poses, fixas):
    """Espalha a mudança pelos ticks de uma pose repetida e atenua cortes grandes."""
    mascaras = [silhouette(pose) for pose in poses]
    alteradas = poses.copy()
    for inicio, fim in zip(fixas, fixas[1:]):
        cursor = inicio
        while cursor + 1 < fim:
            proxima = cursor + 1
            while proxima < fim and np.array_equal(mascaras[cursor], mascaras[proxima]):
                proxima += 1
            if proxima > cursor + 1 and continuidade(mascaras[cursor], mascaras[proxima]) < .96:
                novas = transicao(poses[cursor], poses[proxima], proxima - cursor)
                if novas:
                    caminho = [mascaras[cursor], *map(silhouette, novas), mascaras[proxima]]
                    saltos = [continuidade(a, b) for a, b in zip(caminho, caminho[1:])]
                    original = continuidade(mascaras[cursor], mascaras[proxima])
                    if min(saltos) >= original and sum(s < .60 for s in saltos) <= (original < .60):
                        alteradas[cursor + 1:proxima] = novas
            cursor = proxima
        for centro in range(inicio + 1, fim):
            a, b, c = [silhouette(pose) for pose in alteradas[centro - 1:centro + 2]]
            anterior = min(continuidade(a, b), continuidade(b, c))
            if anterior >= .69:
                continue
            novas = transicao(alteradas[centro - 1], alteradas[centro + 1], 2)
            if novas:
                media = silhouette(novas[0])
                if min(continuidade(a, media), continuidade(media, c)) > anterior + .025:
                    alteradas[centro] = novas[0]
    return alteradas


def linha_de_ataque(acao, visual):
    duracoes, extra = ritmo_de_ataque(acao, visual)
    linha = []
    for i, (_, caixas) in enumerate(visual):
        inicio, fim = i * COUNT // len(visual), (i + 1) * COUNT // len(visual)
        linha.extend((i, inicio + j * (fim - inicio) // duracoes[i], caixas)
                     for j in range(duracoes[i]))
    return linha, extra


def postura(acao, originais):
    if acao == "crouch":
        indices = (0, 8, 14, 22, 31, 40, 50, 59)
        poses = [originais[i] for i in indices]
    else:
        # A defesa do segundo lutador terminava na imagem de saída, em pé.
        mais_baixa = max(topo(pose) for pose in originais[20:45])
        fim = next(i for i in range(20, 45) if topo(originais[i]) >= mais_baixa - 4)
        poses = [originais[i * fim // 6] for i in range(7)]
        poses.append(poses[-1])
    poses[-1] = limitar_altura(poses[-1], min(1, ALTURA_AGACHADO / (CHAO - topo(poses[-1]))))
    return suavizar(poses, [0, 6, 7])


def empacotar(acao, poses, pasta):
    esquerda, cima, direita, fundo = bounds(poses)
    x, y = esquerda // 4 * 4, cima // 4 * 4
    w, h = (direita - x + 3) // 4 * 4, (fundo - y + 3) // 4 * 4
    largura, altura = w * DENSIDADE // 4, h * DENSIDADE // 4
    atlas = Image.new("RGBA", (COLUMNS * largura, ((len(poses) + COLUMNS - 1) // COLUMNS) * altura))
    for i, pose in enumerate(poses):
        tile = pose.crop((x, y, x + w, y + h)).resize((largura, altura), Image.Resampling.LANCZOS)
        atlas.paste(tile, (i % COLUMNS * largura, i // COLUMNS * altura))
    atlas.save(pasta / f"{acao}.png", compress_level=4)
    return (x, y, w, h, len(poses), DENSIDADE), atlas.getchannel("A")


def mascara_jogo(alpha, layout, tick):
    return np.asarray(extrair_pose(alpha, layout, tick).resize((128, 112), Image.Resampling.BOX)) >= 100


def superficie_de_impacto(mascara, ponto, tamanho):
    """Usa a forma ocupada em torno do punho ou do pé como superfície de contacto."""
    x, y = ponto
    x += 32
    w, h = tamanho
    esquerda, direita = max(0, x - w // 2), min(128, x + (w + 1) // 2)
    cima, fundo = max(0, y - h // 2), min(112, y + (h + 1) // 2)
    faixa = np.uint8(mascara[cima:fundo, esquerda:direita])
    _, rotulos = cv2.connectedComponents(faixa)
    linhas, colunas = np.where(rotulos == rotulos[y - cima, x - esquerda])
    return (
        esquerda + int(colunas.min()) - 33, cima + int(linhas.min()) - 1,
        int(np.ptp(colunas)) + 3, int(np.ptp(linhas)) + 3,
    )


def caixas_ataque(pack, acao, linha, extra, escalas, alpha, layout, own, visual):
    lutador = PACK_NAMES.index(pack)
    *_, (w, h) = CONTACTS[acao]
    x, y = CONTACTOS_REVISTOS.get((pack, acao), CONTACTS[acao][lutador][0])
    anterior = None
    for tick, (indice, _, caixas) in enumerate(linha):
        mascara = mascara_jogo(alpha, layout, tick)
        quadrados = [*hurtboxes(mascara), *pushboxes(own, visual, indice)]
        hits = [caixa for caixa in caixas if caixa[0] == "HIT"]
        if hits:
            escala = escalas[tick]
            ponto = (round(32 + escala * (x - 32)), round(108 + escala * (y - 108)))
            contacto = box_for_contact(mascara, anterior, ponto)
            anterior = mascara, contacto
            geometria = superficie_de_impacto(mascara, contacto, (max(8, w - 4), max(7, h - 3)))
            for golpe in hits:
                dano, hit_stun, block_stun = map(int, golpe[-3:])
                quadrados.append((*golpe[:2], *geometria, dano * 3 // 5, hit_stun + extra, block_stun))
        yield from ((acao.upper(), tick + 1, 1, *caixa) for caixa in quadrados)


def preparar(pack, origem, destino, referencia, workers):
    entrada = origem / "poses-diretas" / pack
    saida = destino / "poses-diretas" / pack
    saida.mkdir(parents=True, exist_ok=True)
    layout = read_layout(entrada)
    dados = referencia if pack == "sintra" else read_frames(PACKS / pack)
    sustentada = postura("crouch", ler_atlas(entrada, layout, "crouch"))[-1]

    def preparar_acao(acao):
        originais = ler_atlas(entrada, layout, acao)
        if len(originais) != COUNT:
            raise ValueError("Usa como origem os atlas de 60 amostras, antes de afinar.")
        if acao in POSTURAS:
            poses = postura(acao, originais)
            grelha, alpha = empacotar(acao, poses, saida)
            caixas = []
            for tick in range(len(poses)):
                mascara = mascara_jogo(alpha, grelha, tick)
                push = next(box for box in dados[acao][-1][1] if box[0] == "PUSH")
                # Mantém a largura de separação e ajusta a altura à postura desenhada.
                topo_corpo = int(np.flatnonzero(mascara.any(axis=1))[0])
                y = max(topo_corpo + 8, int(push[3]))
                corpo = (*push[:3], y, push[4], 108 - y, *push[6:])
                caixas.extend((acao.upper(), tick + 1, 1, *caixa) for caixa in (*hurtboxes(mascara), corpo))
            return acao, grelha, caixas

        visual = referencia[acao]
        linha, extra = linha_de_ataque(acao, visual)
        poses = [originais[slot] for _, slot, _ in linha]
        ativos = [tick for tick, (_, _, caixas) in enumerate(linha)
                  if any(caixa[0] == "HIT" for caixa in caixas)]
        if acao.startswith("crouch_"):
            poses[0] = poses[-1] = sustentada
            poses, escalas = baixar_ataque(poses)
            poses = ligar_postura(poses, ativos[0])
            poses = ligar_postura(poses[::-1], len(poses) - ativos[-1] - 1)[::-1]
        else:
            escalas = [1] * len(poses)
        fixas = sorted({0, ativos[0], ativos[-1], len(poses) - 1})
        poses = suavizar(poses, fixas)
        if acao.startswith("crouch_"):
            poses, limites_finais = baixar_ataque(poses)
            escalas = [a * b for a, b in zip(escalas, limites_finais, strict=True)]
        grelha, alpha = empacotar(acao, poses, saida)
        caixas = caixas_ataque(pack, acao, linha, extra, escalas, alpha, grelha, dados[acao], visual)
        return acao, grelha, list(caixas)

    with ThreadPoolExecutor(max_workers=workers) as executor:
        preparados = list(executor.map(preparar_acao, ACOES))
    layout.update({acao: grelha for acao, grelha, _ in preparados})
    with (saida / "atlas.csv").open("w", encoding="utf-8", newline="") as stream:
        stream.write("# ação;x;y;largura;altura[;fotogramas;densidade]\n")
        csv.writer(stream, delimiter=";", lineterminator="\n").writerows(
            (acao, *grelha) for acao, grelha in layout.items())

    pasta_dados = destino / pack
    pasta_dados.mkdir(exist_ok=True)
    with (origem / pack / "combate-hd.csv").open(encoding="utf-8") as stream:
        antigas = [linha for linha in stream if linha.startswith("#") or linha.split(";", 1)[0].lower() not in ACOES]
    with (pasta_dados / "combate-hd.csv").open("w", encoding="utf-8", newline="") as stream:
        stream.writelines(antigas)
        csv.writer(stream, delimiter=";", lineterminator="\n").writerows(
            caixa for _, _, caixas in preparados for caixa in caixas)
    print(f"{pack}: {len(preparados)} animações ligadas aos ticks de combate", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path)
    parser.add_argument("--origem", type=Path, default=PACKS)
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    if args.destino.resolve() == args.origem.resolve():
        parser.error("A origem e o destino têm de ser diferentes.")
    cv2.setNumThreads(1)
    referencia = read_frames(PACKS / "sintra")
    for pack in PACK_NAMES:
        preparar(pack, args.origem, args.destino, referencia, args.workers)
