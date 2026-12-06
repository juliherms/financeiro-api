package br.com.financas.service;

import br.com.financas.config.SaudeFinanceiraProperties;
import br.com.financas.dto.response.AlertaResponse;
import br.com.financas.dto.response.MesProjetadoResponse;
import br.com.financas.dto.response.MetaResponse;
import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.dto.response.SituacaoOrcamentoResponse;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.enums.Cenario;
import br.com.financas.model.enums.CodigoAlerta;
import br.com.financas.model.enums.ReferenciaTipo;
import br.com.financas.model.enums.Severidade;
import br.com.financas.model.enums.SituacaoMeta;
import br.com.financas.model.enums.SituacaoOrcamento;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Alertas calculados na hora, sem persistência (RF38), para o mês corrente e o horizonte da projeção.
 * Ordem: severidade (mais grave primeiro), competência e código.
 */
@Service
public class AlertaService {

    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("MM/yyyy");

    private final ProjecaoService projecaoService;
    private final OrcamentoService orcamentoService;
    private final MetaService metaService;
    private final SaudeFinanceiraService saudeFinanceiraService;
    private final LancamentoRepository lancamentoRepository;
    private final MaterializacaoRecorrenciaService materializacao;
    private final SaudeFinanceiraProperties limites;
    private final Clock clock;

    public AlertaService(ProjecaoService projecaoService, OrcamentoService orcamentoService,
                         MetaService metaService, SaudeFinanceiraService saudeFinanceiraService,
                         LancamentoRepository lancamentoRepository, MaterializacaoRecorrenciaService materializacao,
                         SaudeFinanceiraProperties limites, Clock clock) {
        this.projecaoService = projecaoService;
        this.orcamentoService = orcamentoService;
        this.metaService = metaService;
        this.saudeFinanceiraService = saudeFinanceiraService;
        this.lancamentoRepository = lancamentoRepository;
        this.materializacao = materializacao;
        this.limites = limites;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AlertaResponse> listar(Long usuarioId) {
        YearMonth atual = YearMonth.now(clock);
        materializacao.garantir(usuarioId, null);

        ProjecaoResponse projecao = projecaoService.projetar(usuarioId, null);
        List<AlertaResponse> alertas = new ArrayList<>();
        alertasDeProjecao(projecao, alertas);
        alertasDeOrcamento(usuarioId, atual, alertas);
        alertaDeEndividamento(usuarioId, atual, alertas);
        alertasDeMetas(usuarioId, projecao, atual, alertas);
        alertasDeLancamentosVencidos(usuarioId, alertas);

        alertas.sort(Comparator.comparing(AlertaResponse::severidade, Comparator.reverseOrder())
                .thenComparing(AlertaResponse::competencia)
                .thenComparing(AlertaResponse::codigo));
        return alertas;
    }

    private void alertasDeProjecao(ProjecaoResponse projecao, List<AlertaResponse> alertas) {
        List<MesProjetadoResponse> base = projecao.cenarios().get(Cenario.BASE);
        List<MesProjetadoResponse> pessimista = projecao.cenarios().get(Cenario.PESSIMISTA);
        for (int i = 0; i < base.size(); i++) {
            MesProjetadoResponse mes = base.get(i);
            String competencia = mes.competencia().format(MES);
            if (mes.saldoMes().signum() < 0) {
                alertas.add(new AlertaResponse(CodigoAlerta.SALDO_MENSAL_NEGATIVO_PROJETADO, Severidade.ALTA,
                        mes.competencia(), "O saldo projetado de " + competencia + " é negativo ("
                        + dinheiro(mes.saldoMes()) + ").", null, null));
            }
            if (mes.saldoAcumulado().signum() < 0) {
                alertas.add(new AlertaResponse(CodigoAlerta.SALDO_ACUMULADO_NEGATIVO_PROJETADO, Severidade.CRITICA,
                        mes.competencia(), "O saldo acumulado projetado em " + competencia + " é negativo ("
                        + dinheiro(mes.saldoAcumulado()) + ").", null, null));
            } else if (pessimista.get(i).saldoAcumulado().signum() < 0) {
                alertas.add(new AlertaResponse(CodigoAlerta.RISCO_CENARIO_PESSIMISTA, Severidade.MEDIA,
                        mes.competencia(), "No cenário pessimista o saldo acumulado de " + competencia
                        + " fica negativo (" + dinheiro(pessimista.get(i).saldoAcumulado()) + ").", null, null));
            }
        }
    }

    private void alertasDeOrcamento(Long usuarioId, YearMonth atual, List<AlertaResponse> alertas) {
        for (SituacaoOrcamentoResponse o : orcamentoService.situacoes(usuarioId, atual)) {
            if (o.situacao() == SituacaoOrcamento.DENTRO) {
                continue;
            }
            boolean estourado = o.situacao() == SituacaoOrcamento.ESTOURADO;
            alertas.add(new AlertaResponse(
                    estourado ? CodigoAlerta.ORCAMENTO_ESTOURADO : CodigoAlerta.ORCAMENTO_ATENCAO,
                    estourado ? Severidade.ALTA : Severidade.BAIXA, atual,
                    "O orçamento de '" + o.nome() + "' " + (estourado ? "estourou" : "está perto do limite")
                            + ": " + dinheiro(o.gasto()) + " de " + dinheiro(o.limite())
                            + " (" + o.percentualUsado() + "%).",
                    ReferenciaTipo.CATEGORIA, o.categoriaId()));
        }
    }

    /** Dívidas acima do limite saudável (financas.saude.dividas.saudavel-max, padrão 30%) da receita do mês. */
    private void alertaDeEndividamento(Long usuarioId, YearMonth atual, List<AlertaResponse> alertas) {
        BigDecimal percentual = saudeFinanceiraService.percentualDeDividas(usuarioId, atual);
        if (percentual != null && percentual.compareTo(limites.dividas().saudavelMax()) > 0) {
            alertas.add(new AlertaResponse(CodigoAlerta.ENDIVIDAMENTO_ELEVADO, Severidade.ALTA, atual,
                    "As dívidas comprometem " + percentual + "% da receita de " + atual.format(MES)
                            + " (limite saudável: " + limites.dividas().saudavelMax().stripTrailingZeros().toPlainString()
                            + "%).", null, null));
        }
    }

    private void alertasDeMetas(Long usuarioId, ProjecaoResponse projecao, YearMonth atual,
                                List<AlertaResponse> alertas) {
        for (MetaResponse m : metaService.listar(usuarioId, projecao)) {
            if (m.progresso() != null && m.progresso().situacao() == SituacaoMeta.ATRASADA) {
                alertas.add(new AlertaResponse(CodigoAlerta.META_ATRASADA, Severidade.MEDIA, atual,
                        "A meta '" + m.nome() + "' deve ser atingida só em "
                                + m.progresso().competenciaPrevista().format(MES) + ", depois da data alvo ("
                                + m.dataAlvo().format(DATA) + ").", ReferenciaTipo.META, m.id()));
            }
        }
    }

    private void alertasDeLancamentosVencidos(Long usuarioId, List<AlertaResponse> alertas) {
        LocalDate hoje = LocalDate.now(clock);
        List<Lancamento> vencidos = lancamentoRepository.findByUsuarioIdAndTipoAndStatusAndDataBeforeOrderByDataAscIdAsc(
                usuarioId, TipoLancamento.DESPESA, StatusLancamento.PREVISTO, hoje);
        for (Lancamento l : vencidos) {
            alertas.add(new AlertaResponse(CodigoAlerta.LANCAMENTO_VENCIDO, Severidade.MEDIA, l.getCompetencia(),
                    "A despesa '" + l.getDescricao() + "' de " + dinheiro(l.getValor()) + " venceu em "
                            + l.getData().format(DATA) + " e ainda não foi efetivada.",
                    ReferenciaTipo.LANCAMENTO, l.getId()));
        }
    }

    private static String dinheiro(BigDecimal valor) {
        return NumberFormat.getCurrencyInstance(PT_BR).format(valor).replace(' ', ' ');
    }
}
