package pt.aepombal.tpi.ruinas.modelo;

/** Passos de 60 Hz partilhados pelos dois lutadores. */
public final class RelogioCombate {
    public static final double PASSO = 1.0 / 60.0;
    private static final double INTERVALO_MAXIMO = 6 * PASSO;
    private double acumulado;
    private long instanteAnterior;
    private boolean iniciado;

    public void atualizarAte(long agora, Runnable passo) {
        if (iniciado) atualizar(Math.max(0, agora - instanteAnterior) * 1e-9, passo);
        instanteAnterior = agora;
        iniciado = true;
    }

    public void reiniciar() {
        iniciado = false;
        acumulado = 0;
    }

    public double progressoEntrePassos() {
        return Math.clamp(acumulado / PASSO, 0, 1);
    }

    public void atualizar(double segundos, Runnable passo) {
        if (!Double.isFinite(segundos) || segundos < 0) {
            throw new IllegalArgumentException("Tempo inválido");
        }
        // Depois de um bloqueio longo, limitar os passos antes de voltar a desenhar.
        acumulado += Math.min(segundos, INTERVALO_MAXIMO);
        while (acumulado + 1e-9 >= PASSO) {
            acumulado = Math.max(0, acumulado - PASSO);
            passo.run();
        }
    }
}
