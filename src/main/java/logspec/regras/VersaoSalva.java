package logspec.regras;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Versão de um conjunto de regras. Nunca muda depois de gravada. */
@Entity
@Immutable
@Table(name = "versao_regras")
public class VersaoSalva {

    @Id
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conjunto_id")
    public ConjuntoSalvo conjunto;

    public int numero;

    @JdbcTypeCode(SqlTypes.JSON)
    public String regras;

    @JdbcTypeCode(SqlTypes.JSON)
    public String layout;

    public String comentario;

    @Column(name = "criado_em")
    public Instant criadoEm;
}
