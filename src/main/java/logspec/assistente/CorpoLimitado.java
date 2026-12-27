package logspec.assistente;

import java.io.IOException;
import java.net.http.HttpResponse.BodySubscriber;
import java.net.http.HttpResponse.BodySubscribers;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/** Junta o corpo na memória e desiste se ele passar do máximo. */
final class CorpoLimitado implements BodySubscriber<byte[]> {

    static final class GrandeDemaisException extends IOException {
        private static final long serialVersionUID = 1L;
    }

    private final BodySubscriber<byte[]> destino = BodySubscribers.ofByteArray();
    private final int maximo;
    private Flow.Subscription assinatura;
    private long recebidos;
    private boolean encerrado;

    CorpoLimitado(int maximo) {
        this.maximo = maximo;
    }

    @Override
    public CompletionStage<byte[]> getBody() {
        return destino.getBody();
    }

    @Override
    public void onSubscribe(Flow.Subscription nova) {
        assinatura = nova;
        destino.onSubscribe(nova);
    }

    @Override
    public void onNext(List<ByteBuffer> partes) {
        if (encerrado) {
            return;
        }
        recebidos += partes.stream().mapToLong(ByteBuffer::remaining).sum();
        if (recebidos > maximo) {
            assinatura.cancel();
            onError(new GrandeDemaisException());
        } else {
            destino.onNext(partes);
        }
    }

    @Override
    public void onError(Throwable erro) {
        if (!encerrado) {
            encerrado = true;
            destino.onError(erro);
        }
    }

    @Override
    public void onComplete() {
        if (!encerrado) {
            encerrado = true;
            destino.onComplete();
        }
    }
}
