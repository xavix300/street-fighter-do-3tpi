package pt.aepombal.tpi.ruinas;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/** Preferências do jogador, independentes da configuração de cada partida. */
final class DefinicoesJogo {
    static final DefinicoesJogo ATUAIS = new DefinicoesJogo(Path.of("dados", "definicoes.properties"));

    private final Path ficheiro;
    boolean ecraInteiro = true;
    boolean janela1440p = true;
    double musica = .35;
    double som = .8;
    final BooleanProperty efeitosVisuais = new SimpleBooleanProperty(true);
    final BooleanProperty dadosDeCombate = new SimpleBooleanProperty(false);
    final BooleanProperty ajudaDosControlos = new SimpleBooleanProperty(true);

    DefinicoesJogo(Path ficheiro) {
        this.ficheiro = ficheiro.toAbsolutePath();
        Properties dados = new Properties();
        try (var entrada = Files.newInputStream(ficheiro)) {
            dados.load(entrada);
        } catch (IOException | IllegalArgumentException erro) {
            return;
        }
        ecraInteiro = lerBooleano(dados, "ecraInteiro", ecraInteiro);
        janela1440p = lerBooleano(dados, "janela1440p", janela1440p);
        musica = lerVolume(dados, "musica", musica);
        som = lerVolume(dados, "som", som);
        efeitosVisuais.set(lerBooleano(dados, "efeitosVisuais", efeitosVisuais.get()));
        dadosDeCombate.set(lerBooleano(dados, "dadosDeCombate", dadosDeCombate.get()));
        ajudaDosControlos.set(lerBooleano(dados, "ajudaDosControlos", ajudaDosControlos.get()));
    }

    void guardar() throws IOException {
        Properties dados = new Properties();
        dados.setProperty("ecraInteiro", Boolean.toString(ecraInteiro));
        dados.setProperty("janela1440p", Boolean.toString(janela1440p));
        dados.setProperty("musica", Double.toString(musica));
        dados.setProperty("som", Double.toString(som));
        dados.setProperty("efeitosVisuais", Boolean.toString(efeitosVisuais.get()));
        dados.setProperty("dadosDeCombate", Boolean.toString(dadosDeCombate.get()));
        dados.setProperty("ajudaDosControlos", Boolean.toString(ajudaDosControlos.get()));
        Path pasta = Files.createDirectories(ficheiro.getParent());
        Path temporario = Files.createTempFile(pasta, "definicoes-", ".tmp");
        try {
            try (var saida = Files.newOutputStream(temporario)) {
                dados.store(saida, "TPI Fighter");
            }
            Files.move(temporario, ficheiro, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException erro) {
            Files.move(temporario, ficheiro, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporario);
        }
    }

    private static boolean lerBooleano(Properties dados, String chave, boolean padrao) {
        return switch (dados.getProperty(chave, "")) {
            case "true" -> true;
            case "false" -> false;
            default -> padrao;
        };
    }

    private static double lerVolume(Properties dados, String chave, double padrao) {
        try {
            double valor = Double.parseDouble(dados.getProperty(chave, ""));
            return Double.isFinite(valor) ? Math.clamp(valor, 0, 1) : padrao;
        } catch (NumberFormatException erro) {
            return padrao;
        }
    }
}
