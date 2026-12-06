package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.response.MesProjetadoResponse;
import br.com.financas.dto.response.ParametrosProjecaoResponse;
import br.com.financas.dto.response.PontoSaldoResponse;
import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.dto.response.ResumoProjecaoResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.entity.Recorrencia;
import br.com.financas.model.enums.Cenario;
import br.com.financas.model.enums.Confiabilidade;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.RecorrenciaCompetencia;
import br.com.financas.repository.RecorrenciaRepository;
import br.com.financas.repository.TotalPorCompetencia;
import br.com.financas.repository.TotalVariavelCategoria;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Projeção financeira com cenários (RF29–RF31, PRD §5.3). Somente leitura: recorrências ainda não
 * materializadas entram como valores virtuais, sem persistir nada.
 *
 * <p>Para cada mês do horizonte o valor projetado é: lançamentos existentes (não cancelados) +
 * recorrências vigentes sem lançamento + estimativa de variáveis por categoria,
 * {@code max(média − jáLançado, 0)}. Os cenários só ajustam a parcela <b>estimada</b>.
 *
 * <p>O custo é fixo em poucas consultas agregadas (totais por mês, variáveis por categoria,
 * histórico, recorrências e pares já materializados), independente do horizonte e dos cenários.
 */
@Service
public class ProjecaoService {

    public static final int MINIMO_MESES = 1;
    public static final int MAXIMO_MESES = 24;

    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private final LancamentoRepository lancamentoRepository;
    private final RecorrenciaRepository recorrenciaRepository;
    private final ConfiguracaoFinanceiraRepository configuracaoRepository;
    private final SaldoService saldoService;
    private final Clock clock;

    public ProjecaoService(LancamentoRepository lancamentoRepository, RecorrenciaRepository recorrenciaRepository,
                           ConfiguracaoFinanceiraRepository configuracaoRepository, SaldoService saldoService,
                           Clock clock) {
        this.lancamentoRepository = lancamentoRepository;
        this.recorrenciaRepository = recorrenciaRepository;
        this.configuracaoRepository = configuracaoRepository;
        this.saldoService = saldoService;
        this.clock = clock;
    }

    /** Projeta {@code meses} meses a partir do mês corrente (nulo = horizonte da configuração). */
    @Transactional(readOnly = true)
    public ProjecaoResponse projetar(Long usuarioId, Integer meses) {
        ConfiguracaoFinanceira config = configuracaoRepository.findByUsuarioId(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Configuração financeira não encontrada."));
        int horizonte = meses != null ? meses : config.getHorizonteProjecaoMeses();
        if (horizonte < MINIMO_MESES || horizonte > MAXIMO_MESES) {
            throw new RegraNegocioException("HORIZONTE_INVALIDO",
                    "O horizonte deve estar entre " + MINIMO_MESES + " e " + MAXIMO_MESES + " meses.");
        }

        YearMonth atual = YearMonth.now(clock);
        YearMonth ultimo = atual.plusMonths(horizonte - 1L);

        Map<YearMonth, Parcial> existentes = valoresExistentesEVirtuais(usuarioId, atual, ultimo);
        Historico historico = historicoDeVariaveis(usuarioId, config, atual);
        Map<YearMonth, Estimado> estimados = estimarVariaveis(usuarioId, config, historico, atual, ultimo);
        BigDecimal saldoInicial = saldoService.saldoAcumulado(usuarioId, atual.minusMonths(1));
        Confiabilidade confiabilidade = Confiabilidade.paraHistorico(historico.mesesDisponiveis());

        Map<Cenario, List<MesProjetadoResponse>> cenarios = new EnumMap<>(Cenario.class);
        for (Cenario cenario : Cenario.values()) {
            cenarios.put(cenario, projetarCenario(cenario, config, existentes, estimados, saldoInicial,
                    confiabilidade, atual, ultimo));
        }

        return new ProjecaoResponse(
                OffsetDateTime.now(clock),
                saldoInicial,
                new ParametrosProjecaoResponse(config.getMesesMediaVariaveis(), config.isIncluirReceitasVariaveis(),
                        config.getAjusteOtimistaPct(), config.getAjustePessimistaPct()),
                cenarios,
                resumo(cenarios.get(Cenario.BASE)));
    }

    // ---------- passos 1 e 2: lançamentos existentes + recorrências virtuais ----------

    private Map<YearMonth, Parcial> valoresExistentesEVirtuais(Long usuarioId, YearMonth atual, YearMonth ultimo) {
        Map<YearMonth, Parcial> meses = new HashMap<>();
        for (YearMonth m = atual; !m.isAfter(ultimo); m = m.plusMonths(1)) {
            meses.put(m, new Parcial());
        }
        for (TotalPorCompetencia t : lancamentoRepository.somarPorCompetencia(usuarioId, atual, ultimo)) {
            meses.get(t.competencia()).somar(t.tipo(), t.natureza(), t.total());
        }

        List<Recorrencia> recorrencias = recorrenciaRepository.findByUsuarioIdAndAtivaTrue(usuarioId);
        if (!recorrencias.isEmpty()) {
            Set<RecorrenciaCompetencia> jaMaterializadas =
                    new HashSet<>(lancamentoRepository.findRecorrenciaCompetencias(usuarioId, atual, ultimo));
            for (Map.Entry<YearMonth, Parcial> e : meses.entrySet()) {
                for (Recorrencia r : recorrencias) {
                    if (r.contemCompetencia(e.getKey()) && r.getCategoria().isAtiva()
                            && !jaMaterializadas.contains(new RecorrenciaCompetencia(r.getId(), e.getKey()))) {
                        e.getValue().somar(r.getCategoria().getTipo(), r.getNatureza(), r.getValor());
                    }
                }
            }
        }
        return meses;
    }

    // ---------- passos 3 e 4: médias e estimativas de variáveis ----------

    /** Média por (categoria, tipo) dos últimos K meses fechados e quantos desses meses têm histórico. */
    private Historico historicoDeVariaveis(Long usuarioId, ConfiguracaoFinanceira config, YearMonth atual) {
        int k = config.getMesesMediaVariaveis();
        YearMonth de = atual.minusMonths(k);
        YearMonth ate = atual.minusMonths(1);

        long mesesDisponiveis = lancamentoRepository.somarPorCompetencia(usuarioId, de, ate).stream()
                .map(TotalPorCompetencia::competencia).distinct().count();
        Map<CategoriaTipo, BigDecimal> medias = new HashMap<>();
        if (mesesDisponiveis > 0) {
            Map<CategoriaTipo, BigDecimal> somas = new HashMap<>();
            for (TotalVariavelCategoria t : lancamentoRepository.somarVariaveisRealizadasPorCategoria(usuarioId, de, ate)) {
                somas.merge(new CategoriaTipo(t.categoriaId(), t.tipo()), t.total(), BigDecimal::add);
            }
            BigDecimal divisor = BigDecimal.valueOf(mesesDisponiveis);
            somas.forEach((chave, soma) -> medias.put(chave, soma.divide(divisor, Dinheiro.ESCALA, Dinheiro.ARREDONDAMENTO)));
        }
        return new Historico(medias, (int) mesesDisponiveis);
    }

    /** Parcela estimada (antes dos cenários) de despesas e receitas variáveis de cada mês. */
    private Map<YearMonth, Estimado> estimarVariaveis(Long usuarioId, ConfiguracaoFinanceira config,
                                                      Historico historico, YearMonth atual, YearMonth ultimo) {
        Map<YearMonth, Map<CategoriaTipo, BigDecimal>> lancado = new HashMap<>();
        if (!historico.medias().isEmpty()) {
            for (TotalVariavelCategoria t : lancamentoRepository.somarVariaveisPorCategoria(usuarioId, atual, ultimo)) {
                lancado.computeIfAbsent(t.competencia(), c -> new HashMap<>())
                        .merge(new CategoriaTipo(t.categoriaId(), t.tipo()), t.total(), BigDecimal::add);
            }
        }
        Map<YearMonth, Estimado> estimados = new HashMap<>();
        for (YearMonth m = atual; !m.isAfter(ultimo); m = m.plusMonths(1)) {
            Map<CategoriaTipo, BigDecimal> doMes = lancado.getOrDefault(m, Map.of());
            BigDecimal despesas = Dinheiro.ZERO;
            BigDecimal receitas = Dinheiro.ZERO;
            for (Map.Entry<CategoriaTipo, BigDecimal> media : historico.medias().entrySet()) {
                BigDecimal faltante = media.getValue()
                        .subtract(doMes.getOrDefault(media.getKey(), BigDecimal.ZERO)).max(BigDecimal.ZERO);
                if (media.getKey().tipo() == TipoLancamento.DESPESA) {
                    despesas = despesas.add(faltante);
                } else if (config.isIncluirReceitasVariaveis()) {
                    receitas = receitas.add(faltante);
                }
            }
            estimados.put(m, new Estimado(despesas, receitas));
        }
        return estimados;
    }

    // ---------- passos 5 e 6: cenários e saldo acumulado ----------

    private List<MesProjetadoResponse> projetarCenario(Cenario cenario, ConfiguracaoFinanceira config,
                                                       Map<YearMonth, Parcial> existentes,
                                                       Map<YearMonth, Estimado> estimados, BigDecimal saldoInicial,
                                                       Confiabilidade confiabilidade, YearMonth atual,
                                                       YearMonth ultimo) {
        BigDecimal fatorDespesas = fatorDespesasVariaveis(cenario, config);
        BigDecimal fatorReceitas = cenario == Cenario.PESSIMISTA ? BigDecimal.ZERO : BigDecimal.ONE;

        List<MesProjetadoResponse> serie = new ArrayList<>();
        BigDecimal acumulado = saldoInicial;
        for (YearMonth m = atual; !m.isAfter(ultimo); m = m.plusMonths(1)) {
            Parcial p = existentes.get(m);
            Estimado e = estimados.get(m);
            BigDecimal receitasFixas = Dinheiro.normalizar(p.receitasFixas);
            BigDecimal receitasVariaveis = Dinheiro.normalizar(p.receitasVariaveis.add(e.receitas().multiply(fatorReceitas)));
            BigDecimal despesasFixas = Dinheiro.normalizar(p.despesasFixas);
            BigDecimal despesasVariaveis = Dinheiro.normalizar(p.despesasVariaveis.add(e.despesas().multiply(fatorDespesas)));
            BigDecimal saldoMes = receitasFixas.add(receitasVariaveis).subtract(despesasFixas).subtract(despesasVariaveis);
            // Antes da competência do saldo inicial o acumulado fica fixo, como em SaldoService.
            if (!m.isBefore(config.getCompetenciaSaldoInicial())) {
                acumulado = acumulado.add(saldoMes);
            }
            serie.add(new MesProjetadoResponse(m, receitasFixas, receitasVariaveis, despesasFixas, despesasVariaveis,
                    saldoMes, Dinheiro.normalizar(acumulado), confiabilidade));
        }
        return serie;
    }

    private static BigDecimal fatorDespesasVariaveis(Cenario cenario, ConfiguracaoFinanceira config) {
        return switch (cenario) {
            case BASE -> BigDecimal.ONE;
            case OTIMISTA -> BigDecimal.ONE.subtract(config.getAjusteOtimistaPct().divide(CEM));
            case PESSIMISTA -> BigDecimal.ONE.add(config.getAjustePessimistaPct().divide(CEM));
        };
    }

    private static ResumoProjecaoResponse resumo(List<MesProjetadoResponse> base) {
        MesProjetadoResponse menor = base.get(0);
        List<YearMonth> negativos = new ArrayList<>();
        for (MesProjetadoResponse mes : base) {
            if (mes.saldoAcumulado().compareTo(menor.saldoAcumulado()) < 0) {
                menor = mes;
            }
            if (mes.saldoAcumulado().signum() < 0) {
                negativos.add(mes.competencia());
            }
        }
        return new ResumoProjecaoResponse(new PontoSaldoResponse(menor.competencia(), menor.saldoAcumulado()), negativos);
    }

    // ---------- estruturas auxiliares ----------

    private record CategoriaTipo(Long categoriaId, TipoLancamento tipo) {
    }

    private record Historico(Map<CategoriaTipo, BigDecimal> medias, int mesesDisponiveis) {
    }

    private record Estimado(BigDecimal despesas, BigDecimal receitas) {
    }

    /** Acumulador mutável dos valores reais/virtuais de um mês. */
    private static final class Parcial {
        private BigDecimal receitasFixas = BigDecimal.ZERO;
        private BigDecimal receitasVariaveis = BigDecimal.ZERO;
        private BigDecimal despesasFixas = BigDecimal.ZERO;
        private BigDecimal despesasVariaveis = BigDecimal.ZERO;

        void somar(TipoLancamento tipo, Natureza natureza, BigDecimal valor) {
            if (tipo == TipoLancamento.RECEITA) {
                if (natureza == Natureza.FIXA) {
                    receitasFixas = receitasFixas.add(valor);
                } else {
                    receitasVariaveis = receitasVariaveis.add(valor);
                }
            } else if (natureza == Natureza.FIXA) {
                despesasFixas = despesasFixas.add(valor);
            } else {
                despesasVariaveis = despesasVariaveis.add(valor);
            }
        }
    }
}
