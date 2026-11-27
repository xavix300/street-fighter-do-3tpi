package pt.aepombal.tpi.ruinas.logica;

/** Parâmetros de feedback do protótipo, independentes das entidades e do motor gráfico. */
public record ReacaoContacto(int pausaFrames, double velocidadeRecuo, int recuoFrames) {

    /** A pausa é partilhada e varia com a força do golpe e com a guarda. */
    public static ReacaoContacto calcular(boolean bloqueado, int dano, double atacanteX, double defensorX) {
        int pausa = dano <= 350 ? 3 : dano < 750 ? 4 : 5;
        if (bloqueado) pausa--;
        double velocidade = bloqueado ? 90.0 : 150.0;
        if (defensorX < atacanteX) {
            velocidade = -velocidade;
        }
        return new ReacaoContacto(pausa, velocidade, 9);
    }
}
