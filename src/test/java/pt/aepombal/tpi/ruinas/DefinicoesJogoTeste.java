package pt.aepombal.tpi.ruinas;

import java.nio.file.Files;
import java.nio.file.Path;

public final class DefinicoesJogoTeste {
    public static void main(String[] args) throws Exception {
        Path pasta = Files.createTempDirectory(Path.of("target"), "preferencias-");
        Path ficheiro = pasta.resolve("definicoes.properties");
        try {
            var definicoes = new DefinicoesJogo(ficheiro);
            verificar(definicoes.ecraInteiro && definicoes.efeitosVisuais.get(), "Valores de origem");
            definicoes.ecraInteiro = false;
            definicoes.musica = 0;
            definicoes.som = .45;
            definicoes.efeitosVisuais.set(false);
            definicoes.dadosDeCombate.set(true);
            definicoes.ajudaDosControlos.set(false);
            definicoes.guardar();
            var recarregadas = new DefinicoesJogo(ficheiro);
            verificar(!recarregadas.ecraInteiro && recarregadas.musica == 0 && recarregadas.som == .45,
                    "Vídeo e volumes são guardados");
            verificar(!recarregadas.efeitosVisuais.get() && recarregadas.dadosDeCombate.get()
                    && !recarregadas.ajudaDosControlos.get(), "Opções do combate são guardadas");
            recarregadas.som = .7;
            recarregadas.guardar();
            verificar(new DefinicoesJogo(ficheiro).som == .7, "As edições seguintes substituem a configuração");

            Files.writeString(ficheiro, "som=2\nmusica=NaN\necraInteiro=invalido\najudaDosControlos=false\n");
            var corrigidas = new DefinicoesJogo(ficheiro);
            verificar(corrigidas.som == 1 && corrigidas.musica == .35 && corrigidas.ecraInteiro
                    && !corrigidas.ajudaDosControlos.get(), "Configuração parcial ou inválida é recuperada");
            System.out.println("Definições: valores de origem, gravação, reabertura e valores inválidos: OK");
        } finally {
            Files.deleteIfExists(ficheiro);
            Files.deleteIfExists(pasta);
        }
    }

    private static void verificar(boolean condicao, String mensagem) {
        if (!condicao) throw new AssertionError(mensagem);
    }
}
