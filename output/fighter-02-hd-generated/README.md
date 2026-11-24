# Animações HD do Lutador 02

O jogo usa PNG transparentes de 512 × 448 em `fighter_02_hd` e inclui uma cópia de 128 × 112 em `fighter_02`. Os 25 ataques têm 30 frames cada. O manifesto de cada ataque divide esses frames entre preparação, contacto e recuperação.

## Fontes e reprodução

A pasta `sheets` contém 25 folhas com 453 poses desenhadas. As restantes ações partem das poses HD dos lotes 01 e 02. O ficheiro `planos-originais.json` descreve as contagens e fases das poses de origem.

Na raiz do projeto, com Python, Pillow, NumPy e opencv-python-headless 4.12 instalados, executar por ordem:

```powershell
python -B output/fighter-02-hd-generated/processar_sheets.py
python -B tools/normalizar_poses.py
python -B tools/preparar_ataques_30.py target/f2-poses src/main/resources/assets/textures/fighters
```

O primeiro passo segue a silhueta para recuperar as partes do corpo que cruzam os limites das células. O segundo corrige as mudanças de escala dentro das sequências, alinha os pés e seleciona as poses de entrada e saída dos golpes baixos. O terceiro interpola movimento entre as poses de cada fase e escreve os recursos usados pelo jogo.
