package pt.aepombal.tpi.ruinas.logica;

import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;

/** Teste executável sem dependências adicionais. */
public final class ReacaoContactoTeste {
    public static void main(String[] args) {
        verificar(false, AcaoCombate.LP, 100, 200, 3, 150);
        verificar(true, AcaoCombate.LP, 100, 200, 2, 90);
        verificar(false, AcaoCombate.MP, 200, 100, 4, -150);
        verificar(true, AcaoCombate.MP, 200, 100, 3, -90);
        verificar(false, AcaoCombate.HP, 100, 100, 7, 150);
        verificar(true, AcaoCombate.HP, 100, 100, 6, 90);
        verificar(false, AcaoCombate.AXE_KICK, 100, 100, 7, 150);
        System.out.println("Reações de contacto: OK");
    }

    private static void verificar(boolean bloqueado, AcaoCombate acao, double atacanteX, double defensorX,
                                  int pausaEsperada, double velocidadeEsperada) {
        ReacaoContacto reacao = ReacaoContacto.calcular(bloqueado, acao.nivelForca(), atacanteX, defensorX);
        if (reacao.pausaFrames() != pausaEsperada || reacao.recuoFrames() != 9
                || reacao.velocidadeRecuo() != velocidadeEsperada) {
            throw new AssertionError("Reação de contacto incorreta: " + reacao);
        }
    }
}
