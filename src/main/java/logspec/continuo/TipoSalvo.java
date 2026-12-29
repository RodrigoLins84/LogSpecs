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
import logspec.regras.ConjuntoSalvo;

/** Tipo de log no banco. */
@Entity
@Table(name = "tipo_log")
public class TipoSalvo {

    @Id
    public UUID id;

    public String nome;

    public String descricao;

    /** Vale sempre a versão mais nova dele. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conjunto_id")
    public ConjuntoSalvo conjunto;

    @Column(name = "criado_em")
    public Instant criadoEm;
}
