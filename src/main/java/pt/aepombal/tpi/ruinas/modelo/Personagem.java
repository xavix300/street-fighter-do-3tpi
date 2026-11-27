package pt.aepombal.tpi.ruinas.modelo;

/** Identidade visual independente do lado e das regras de combate. */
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
    public String pastaSprites() { return "/assets/textures/fighters/" + pack + "/"; }
    public String caminhoAtlas(AcaoCombate acao) {
        return "/assets/textures/fighters/poses-diretas/" + pack + "/" + acao.pastaAssets() + ".png";
    }

    public String caminhoPose(AcaoCombate acao, int pose) {
        String nome = acao.pastaAssets();
        return pastaSprites() + nome + "/" + nome + "_%03d.png".formatted(pose + 1);
    }
}
