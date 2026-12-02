package pt.aepombal.tpi.ruinas.modelo;

/** Identidade, recursos e comandos próprios de cada lutador, independentes do lado. */
public enum Personagem {
    LUTADOR_01("Lutador 01", "fighter_01_hd"),
    LUTADOR_02("Lutador 02", "fighter_02_hd"),
    SINTRA("Sintra", "sintra");

    private final String nome;
    private final String pack;

    Personagem(String nome, String pack) {
        this.nome = nome;
        this.pack = pack;
    }

    public String nome() { return nome; }

    public boolean permiteAtaque(AcaoCombate acao) {
        return acao.eNormal() || temGolpesExtras() && acao.eAtaque();
    }

    private boolean temGolpesExtras() {
        return this == LUTADOR_01 || this == LUTADOR_02;
    }

    /** Combinações de chão relativas ao adversário. Cima é tratado pelo salto. */
    public AcaoCombate selecionarAtaque(AcaoCombate botao, boolean baixo, int direcao) {
        if (temGolpesExtras()) {
            if (direcao < 0 && botao == AcaoCombate.MP) {
                return baixo ? AcaoCombate.ANTI_AIR_CROUCH_MP : AcaoCombate.ANTI_AIR_MP;
            }
            if (!baixo && direcao > 0) {
                return switch (botao) {
                    case MP -> AcaoCombate.COLLARBONE_BREAKER;
                    case HP -> AcaoCombate.SOLAR_PLEXUS;
                    case HK -> AcaoCombate.WHIRLWIND_KICK;
                    default -> botao;
                };
            }
            if (!baixo && direcao < 0) {
                return switch (botao) {
                    case HP -> AcaoCombate.SHORT_UPPERCUT;
                    case HK -> AcaoCombate.AXE_KICK;
                    default -> botao;
                };
            }
        }
        return botao.selecionarAtaque(baixo, direcao);
    }

    public String pastaSprites() { return "/assets/textures/fighters/" + pack + "/"; }
    private String pastaAtlas() { return "/assets/textures/fighters/poses-diretas/" + pack + "/"; }
    public String caminhoAtlas(AcaoCombate acao) {
        return pastaAtlas() + acao.pastaAssets() + ".png";
    }
    public String caminhoLayoutAtlas() { return pastaAtlas() + "atlas.csv"; }

    public String caminhoPose(AcaoCombate acao, int pose) {
        String nome = acao.pastaAssets();
        return pastaSprites() + nome + "/" + nome + "_%03d.png".formatted(pose + 1);
    }
}
