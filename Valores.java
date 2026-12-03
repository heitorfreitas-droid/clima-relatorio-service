package br.edu.ucsal.clima.relatorios;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

/** Conversão de valores das fontes (listas, objetos, datas) em texto legível nos arquivos exportados. */
final class Valores {

    static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private Valores() {
    }

    static String texto(Object valor) {
        if (valor == null) return "";
        if (valor instanceof Collection<?> lista) {
            return lista.stream().map(Valores::texto).collect(Collectors.joining(", "));
        }
        if (valor instanceof Map<?, ?> mapa) {
            return mapa.entrySet().stream()
                .map(e -> e.getKey() + "=" + texto(e.getValue()))
                .collect(Collectors.joining("; "));
        }
        if (valor instanceof OffsetDateTime data) return data.format(DATA_HORA);
        return valor.toString().replace('\r', ' ').replace('\n', ' ');
    }
}
