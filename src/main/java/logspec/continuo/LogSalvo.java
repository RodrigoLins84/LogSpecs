package logspec.continuo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/** Log de uma máquina no banco. Só as colunas alteradas são gravadas: as do envio mudam por outro caminho. */
@Entity
@Table(name = "log_maquina")
@DynamicUpdate
public class LogSalvo {

    @Id
    public UUID id;

    public String maquina;

    public String nome;

    public String caminho;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tipo_id")
    public TipoSalvo tipo;

    @Column(name = "chave_sha256")
    public String chaveSha256;

    @Column(name = "ultimo_recebimento", insertable = false, updatable = false)
    public Instant ultimoRecebimento;

    @Column(name = "criado_em")
    public Instant criadoEm;
}
