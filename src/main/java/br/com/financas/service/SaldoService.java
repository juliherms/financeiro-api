package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.TotalPorCompetencia;
import br.com.financas.repository.TotalPorTipo;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cálculo de saldos (PRD §5.2). Somente leitura: não escreve nem materializa recorrências.
 * Lançamentos CANCELADOS são ignorados (RN03) e toda consulta filtra por usuário (RN04).
 *
 * <pre>
 * saldoMes(m)       = receitas(m) − despesas(m)
 * saldoAcumulado(m) = saldoInicial + Σ saldoMes(k), competenciaSaldoInicial ≤ k ≤ m
 * </pre>
 * Para competências anteriores à {@code competenciaSaldoInicial} o acumulado é o próprio saldo inicial.
 */
@Service
public class SaldoService {

    /** Totais de receitas ou despesas de uma competência. {@code total = fixas + variaveis = realizado + previsto}. */
    public record Totais(BigDecimal fixas, BigDecimal variaveis, BigDecimal realizado, BigDecimal previsto) {

        public BigDecimal total() {
            return fixas.add(variaveis);
        }
    }

    /** Movimento (receitas e despesas) de uma competência. */
    public record MovimentoMensal(YearMonth competencia, Totais receitas, Totais despesas) {

        public BigDecimal saldoMes() {
            return receitas.total().subtract(despesas.total());
        }

        public BigDecimal saldoMesRealizado() {
            return receitas.realizado().subtract(despesas.realizado());
        }
    }

    /** Movimento de um mês com o saldo acumulado ao final dele. */
    public record SaldoMensal(MovimentoMensal movimento, BigDecimal saldoAcumulado) {
    }

    private final LancamentoRepository lancamentoRepository;
    private final ConfiguracaoFinanceiraRepository configuracaoRepository;

    public SaldoService(LancamentoRepository lancamentoRepository,
                        ConfiguracaoFinanceiraRepository configuracaoRepository) {
        this.lancamentoRepository = lancamentoRepository;
        this.configuracaoRepository = configuracaoRepository;
    }

    /** Movimento de cada mês de [de, ate], todos presentes (zerados quando não há lançamentos). */
    @Transactional(readOnly = true)
    public Map<YearMonth, MovimentoMensal> movimentoPorMes(Long usuarioId, YearMonth de, YearMonth ate) {
        Map<YearMonth, Bucket> receitas = new LinkedHashMap<>();
        Map<YearMonth, Bucket> despesas = new LinkedHashMap<>();
        for (YearMonth m = de; !m.isAfter(ate); m = m.plusMonths(1)) {
            receitas.put(m, new Bucket());
            despesas.put(m, new Bucket());
        }
        for (TotalPorCompetencia linha : lancamentoRepository.somarPorCompetencia(usuarioId, de, ate)) {
            Map<YearMonth, Bucket> destino = linha.tipo() == TipoLancamento.RECEITA ? receitas : despesas;
            destino.get(linha.competencia()).somar(linha.natureza(), linha.status(), linha.total());
        }
        Map<YearMonth, MovimentoMensal> resultado = new LinkedHashMap<>();
        receitas.forEach((m, r) -> resultado.put(m, new MovimentoMensal(m, r.totais(), despesas.get(m).totais())));
        return resultado;
    }

    /** Saldo acumulado ao final da competência. */
    @Transactional(readOnly = true)
    public BigDecimal saldoAcumulado(Long usuarioId, YearMonth competencia) {
        return acumuladoAte(usuarioId, configuracao(usuarioId), competencia);
    }

    /** Série mês a mês de [de, ate] com o saldo acumulado de cada mês (RF28). */
    @Transactional(readOnly = true)
    public List<SaldoMensal> serie(Long usuarioId, YearMonth de, YearMonth ate) {
        ConfiguracaoFinanceira cfg = configuracao(usuarioId);
        YearMonth inicio = cfg.getCompetenciaSaldoInicial();
        Map<YearMonth, MovimentoMensal> movimentos = movimentoPorMes(usuarioId, de, ate);

        BigDecimal acumulado = de.isAfter(inicio)
                ? acumuladoAte(usuarioId, cfg, de.minusMonths(1))
                : Dinheiro.normalizar(cfg.getSaldoInicial());
        List<SaldoMensal> serie = new ArrayList<>();
        for (MovimentoMensal movimento : movimentos.values()) {
            if (!movimento.competencia().isBefore(inicio)) {
                acumulado = acumulado.add(movimento.saldoMes());
            }
            serie.add(new SaldoMensal(movimento, Dinheiro.normalizar(acumulado)));
        }
        return serie;
    }

    private BigDecimal acumuladoAte(Long usuarioId, ConfiguracaoFinanceira cfg, YearMonth competencia) {
        BigDecimal saldoInicial = Dinheiro.normalizar(cfg.getSaldoInicial());
        YearMonth inicio = cfg.getCompetenciaSaldoInicial();
        if (competencia.isBefore(inicio)) {
            return saldoInicial;
        }
        BigDecimal liquido = Dinheiro.ZERO;
        for (TotalPorTipo linha : lancamentoRepository.somarPorTipo(usuarioId, inicio, competencia)) {
            liquido = linha.tipo() == TipoLancamento.RECEITA
                    ? liquido.add(linha.total())
                    : liquido.subtract(linha.total());
        }
        return Dinheiro.normalizar(saldoInicial.add(liquido));
    }

    private ConfiguracaoFinanceira configuracao(Long usuarioId) {
        return configuracaoRepository.findByUsuarioId(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Configuração financeira não encontrada."));
    }

    /** Acumulador mutável dos totais de um tipo em uma competência. */
    private static final class Bucket {
        private BigDecimal fixas = Dinheiro.ZERO;
        private BigDecimal variaveis = Dinheiro.ZERO;
        private BigDecimal realizado = Dinheiro.ZERO;
        private BigDecimal previsto = Dinheiro.ZERO;

        void somar(Natureza natureza, StatusLancamento status, BigDecimal valor) {
            if (natureza == Natureza.FIXA) {
                fixas = fixas.add(valor);
            } else {
                variaveis = variaveis.add(valor);
            }
            if (status == StatusLancamento.REALIZADO) {
                realizado = realizado.add(valor);
            } else {
                previsto = previsto.add(valor);
            }
        }

        Totais totais() {
            return new Totais(Dinheiro.normalizar(fixas), Dinheiro.normalizar(variaveis),
                    Dinheiro.normalizar(realizado), Dinheiro.normalizar(previsto));
        }
    }
}
