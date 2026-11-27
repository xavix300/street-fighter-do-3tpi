package pt.aepombal.tpi.ruinas.logica;

/** Teste executável sem dependências adicionais. */
public final class ReacaoContactoTeste {
    public static void main(String[] args) {
        verificar(false, 300, 100, 200, 3, 150);
        verificar(true, 300, 100, 200, 2, 90);
        verificar(false, 600, 200, 100, 4, -150);
        verificar(true, 600, 200, 100, 3, -90);
        verificar(false, 800, 100, 100, 5, 150);
        verificar(true, 800, 100, 100, 4, 90);
        System.out.println("Reações de contacto: OK");
    }

    private static void verificar(boolean bloqueado, int dano, double atacanteX, double defensorX,
                                  int pausaEsperada, double velocidadeEsperada) {
        ReacaoContacto reacao = ReacaoContacto.calcular(bloqueado, dano, atacanteX, defensorX);
        if (reacao.pausaFrames() != pausaEsperada || reacao.recuoFrames() != 9
                || reacao.velocidadeRecuo() != velocidadeEsperada) {
            throw new AssertionError("Reação de contacto incorreta: " + reacao);
        }
    }
}
