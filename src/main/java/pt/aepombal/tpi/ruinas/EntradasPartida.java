package pt.aepombal.tpi.ruinas;

import javafx.scene.input.KeyCode;
import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Dois esquemas de teclado sem teclas sobrepostas, convertidos para a máscara comum. */
final class EntradasPartida {
    private static final KeyCode[][] TECLAS = {
            {KeyCode.W, KeyCode.S, KeyCode.A, KeyCode.D, KeyCode.U, KeyCode.I, KeyCode.O,
                    KeyCode.J, KeyCode.K, KeyCode.L, KeyCode.T},
            {KeyCode.UP, KeyCode.DOWN, KeyCode.LEFT, KeyCode.RIGHT, KeyCode.NUMPAD7, KeyCode.NUMPAD8,
                    KeyCode.NUMPAD9, KeyCode.NUMPAD4, KeyCode.NUMPAD5, KeyCode.NUMPAD6, KeyCode.NUMPAD0}
    };
    private static final int[] MASCARAS = {1, 2, 4, 8, 0x4000, 0x8000, 0x200, 0x1000, 0x2000, 0x100, 0x20};
    private final Set<KeyCode> premidas = EnumSet.noneOf(KeyCode.class);
    private final List<ArrayDeque<Pressao>> pressoes = List.of(new ArrayDeque<>(), new ArrayDeque<>());

    record Pressao(int botoes, int novo) { }

    boolean premir(KeyCode tecla) {
        if (!premidas.add(tecla)) return false;
        for (int teclado = 0; teclado < TECLAS.length; teclado++) {
            for (int i = 0; i < MASCARAS.length; i++) {
                if (TECLAS[teclado][i] == tecla && (MASCARAS[i] & 14) == 0) {
                    pressoes.get(teclado).addLast(new Pressao(teclado(teclado), MASCARAS[i]));
                }
            }
        }
        return true;
    }

    void libertar(KeyCode tecla) { premidas.remove(tecla); }
    void limpar() {
        premidas.clear();
        pressoes.forEach(ArrayDeque::clear);
    }

    Pressao proximaPressao(int indice) {
        return pressoes.get(indice).pollFirst();
    }

    void limparPressoes() {
        pressoes.forEach(ArrayDeque::clear);
    }

    int teclado(int indice) {
        int resultado = 0;
        for (int i = 0; i < MASCARAS.length; i++) {
            if (premidas.contains(TECLAS[indice][i])) resultado |= MASCARAS[i];
        }
        return resultado;
    }

    int botoes(ConfiguracaoPartida config, int jogador, int comando1, int comando2) {
        int indice = fonteTeclado(config, jogador);
        return (indice < 0 ? 0 : teclado(indice)) | botoesComando(config, jogador, comando1, comando2);
    }

    int fonteTeclado(ConfiguracaoPartida config, int jogador) {
        if (!config.versus()) return jogador == 0 ? 0 : -1;
        return switch (config.fonte(jogador)) {
            case TECLADO_1 -> 0;
            case TECLADO_2 -> 1;
            default -> -1;
        };
    }

    int botoesComando(ConfiguracaoPartida config, int jogador, int comando1, int comando2) {
        if (!config.versus()) return jogador == 0 ? comando1 : 0;
        return switch (config.fonte(jogador)) {
            case COMANDO_1 -> comando1;
            case COMANDO_2 -> comando2;
            default -> 0;
        };
    }

    static int direcao(int botoes) {
        return ((botoes & 8) != 0 ? 1 : 0) - ((botoes & 4) != 0 ? 1 : 0);
    }

    static boolean saltar(int botoes) { return (botoes & 3) == 1; }
}
