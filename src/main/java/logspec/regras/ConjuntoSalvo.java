package logspec.regras;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Conjunto de regras no banco. O nome é sempre o da versão mais nova. */
@Entity
@Table(name = "conjunto_regras")
public class ConjuntoSalvo {

    @Id
    public UUID id;

    public String nome;

    @Column(name = "criado_em")
    public Instant criadoEm;
}
