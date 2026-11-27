package pt.aepombal.tpi.ruinas.modelo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

/** Carrega a frame data e as propriedades de impacto de cada ataque. */
public final class RepositorioGolpes {

    private static final int COLUNAS = 13;

    public Map<AcaoCombate, DefinicaoGolpe> carregar(Path ficheiro)
            throws DadosCombateException {
        try {
            Map<AcaoCombate, DefinicaoGolpe> golpes = new EnumMap<>(AcaoCombate.class);
            for (String linha : Files.readAllLines(ficheiro, StandardCharsets.UTF_8)) {
                if (linha.isBlank() || linha.strip().startsWith("#")) {
                    continue;
                }
                DefinicaoGolpe golpe = ler(linha);
                if (golpes.put(golpe.acao(), golpe) != null) {
                    throw new DadosCombateException("Golpe repetido: " + golpe.acao());
                }
            }
            return Map.copyOf(golpes);
        } catch (IOException e) {
            throw new DadosCombateException("Não foi possível ler " + ficheiro, e);
        }
    }

    private DefinicaoGolpe ler(String linha) throws DadosCombateException {
        String[] d = linha.split(";", -1);
        if (d.length != COLUNAS) {
            throw new DadosCombateException("Linha de golpes inválida: " + linha);
        }
        try {
            return new DefinicaoGolpe(
                    AcaoCombate.porCodigo(d[0]), inteiro(d[1]), inteiro(d[2]), inteiro(d[3]),
                    inteiro(d[4]), real(d[5]), real(d[6]), TipoGolpe.valueOf(d[7].trim()),
                    Boolean.parseBoolean(d[8].trim()), real(d[9]),
                    Boolean.parseBoolean(d[10].trim()), Boolean.parseBoolean(d[11].trim()),
                    inteiro(d[12]));
        } catch (IllegalArgumentException e) {
            throw new DadosCombateException("Dados de golpe inválidos: " + linha, e);
        }
    }

    private int inteiro(String texto) {
        return Integer.parseInt(texto.trim());
    }

    private double real(String texto) {
        return Double.parseDouble(texto.trim());
    }
}
