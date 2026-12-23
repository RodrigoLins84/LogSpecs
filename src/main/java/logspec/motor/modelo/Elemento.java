package logspec.motor.modelo;

import java.util.List;

/** Peça de um {@code padrao}. */
public sealed interface Elemento {

    /** Texto igual ao escrito, com qualquer quantidade de espaços onde houver espaço. */
    record Fixo(String texto) implements Elemento {
    }

    /** Valor capturado. {@code mascara} só existe no formato {@link Formato#DATA_HORA}. */
    record Variavel(String nome, Formato formato, String mascara) implements Elemento {
    }

    /** Uma das opções. {@code nome} é opcional; se presente, guarda o valor encontrado. */
    record UmDe(List<String> valores, String nome) implements Elemento {
        public UmDe {
            valores = Listas.copiar(valores);
        }
    }

    /** Um ou mais espaços ou tabulações. */
    record Espaco() implements Elemento {
    }

    /** Trecho que pode faltar. */
    record Opcional(List<Elemento> itens) implements Elemento {
        public Opcional {
            itens = Listas.copiar(itens);
        }
    }
}
