package logspec.analise;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import logspec.regras.VersaoSalva;

/**
 * Análise no banco. Os relatórios e os eventos ficam de fora desta classe: são grandes e gravados por
 * {@link GravadorResultado}.
 */
@Entity
@Table(name = "analise")
public class AnaliseSalva {

    @Id
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "versao_regras_id")
    public VersaoSalva versao;

    @Enumerated(EnumType.STRING)
    public Situacao situacao;

    @Column(name = "data_referencia")
    public LocalDate dataReferencia;

    public String erro;

    @Column(name = "inicio_log")
    public LocalDateTime inicioLog;

    @Column(name = "fim_log")
    public LocalDateTime fimLog;

    @Column(name = "criada_em")
    public Instant criadaEm;

    @Column(name = "concluida_em")
    public Instant concluidaEm;

    @OneToMany(mappedBy = "analise", cascade = CascadeType.PERSIST)
    @OrderBy("ordem")
    public List<ArquivoSalvo> arquivos = new ArrayList<>();
}
