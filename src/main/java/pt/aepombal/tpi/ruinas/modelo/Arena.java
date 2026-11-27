package pt.aepombal.tpi.ruinas.modelo;

import java.util.Locale;

public enum Arena {
    OFICINA("Oficina", "oficina.jpg"),
    CORREDOR_PRINCIPAL("Corredor Principal", "corredor-principal.png"),
    ATRIO("Átrio", "atrio.png");

    private final String nome;
    private final String ficheiro;

    Arena(String nome, String ficheiro) {
        this.nome = nome;
        this.ficheiro = ficheiro;
    }

    public String nome() { return nome; }
    public String nomeNoEcra() { return nome.toUpperCase(Locale.ROOT); }
    public String recurso() { return "/assets/textures/arena/" + ficheiro; }
}
