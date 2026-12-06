package br.com.financas.service;

import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Recorrencia;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.RecorrenciaRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Materialização de recorrências (RF19): gera o lançamento PREVISTO de cada recorrência vigente.
 *
 * <p>É <b>idempotente</b>: existe a unicidade {@code (recorrencia_id, competencia)} no banco e a
 * criação só ocorre para recorrências que ainda não têm lançamento na competência. A materialização
 * sob demanda e a do job rodam em transação própria ({@code REQUIRES_NEW}), de modo que consultas de
 * leitura possam chamá-la sem tornar-se de escrita e que uma corrida entre job e requisição
 * (violação da unicidade) seja tratada como "já materializado".
 */
@Service
public class MaterializacaoRecorrenciaService {

    private static final Logger log = LoggerFactory.getLogger(MaterializacaoRecorrenciaService.class);
    private static final int TENTATIVAS = 2;

    private final RecorrenciaRepository recorrenciaRepository;
    private final LancamentoRepository lancamentoRepository;
    private final Clock clock;
    private final TransactionTemplate transacaoIsolada;

    public MaterializacaoRecorrenciaService(RecorrenciaRepository recorrenciaRepository,
                                            LancamentoRepository lancamentoRepository, Clock clock,
                                            PlatformTransactionManager transactionManager) {
        this.recorrenciaRepository = recorrenciaRepository;
        this.lancamentoRepository = lancamentoRepository;
        this.clock = clock;
        this.transacaoIsolada = new TransactionTemplate(transactionManager);
        this.transacaoIsolada.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Garante a materialização sob demanda ao consultar uma competência (RF19): só atua se a
     * competência é ≤ mês atual + 1. Com {@code competencia} nula (consulta sem filtro), garante o
     * mês corrente e o seguinte.
     */
    public void garantir(Long usuarioId, YearMonth competencia) {
        YearMonth atual = YearMonth.now(clock);
        YearMonth limite = atual.plusMonths(1);
        List<YearMonth> alvo;
        if (competencia == null) {
            alvo = List.of(atual, limite);
        } else if (competencia.isAfter(limite)) {
            alvo = List.of();
        } else {
            alvo = List.of(competencia);
        }
        alvo.forEach(c -> materializarIsolado(usuarioId, c));
    }

    /**
     * Garante a materialização de cada competência de [de, ate] que seja ≤ mês atual + 1 (RF19),
     * usado pela série mês a mês.
     */
    public void garantirPeriodo(Long usuarioId, YearMonth de, YearMonth ate) {
        YearMonth limite = YearMonth.now(clock).plusMonths(1);
        YearMonth ultimo = ate.isAfter(limite) ? limite : ate;
        for (YearMonth c = de; !c.isAfter(ultimo); c = c.plusMonths(1)) {
            materializarIsolado(usuarioId, c);
        }
    }

    /** Job diário (01:00): mês corrente e seguinte de todos os usuários com recorrência ativa. */
    public void materializarTodos() {
        YearMonth atual = YearMonth.now(clock);
        for (Long usuarioId : recorrenciaRepository.findUsuarioIdsComRecorrenciaAtiva()) {
            for (YearMonth c : List.of(atual, atual.plusMonths(1))) {
                try {
                    materializarIsolado(usuarioId, c);
                } catch (RuntimeException e) {
                    log.error("Falha ao materializar recorrências do usuário {} em {}", usuarioId, c, e);
                }
            }
        }
    }

    /**
     * Gera, na transação corrente, os lançamentos do mês corrente e do seguinte para uma única
     * recorrência (usado ao criar/alterar a regra, quando ela ainda não foi comitada).
     */
    @Transactional
    public void gerarCorrenteESeguinte(Recorrencia recorrencia) {
        YearMonth atual = YearMonth.now(clock);
        LocalDateTime agora = LocalDateTime.now(clock);
        for (YearMonth c : List.of(atual, atual.plusMonths(1))) {
            if (podeGerar(recorrencia, c)
                    && !lancamentoRepository.existsByRecorrenciaIdAndCompetencia(recorrencia.getId(), c)) {
                lancamentoRepository.save(novoLancamento(recorrencia, c, agora));
            }
        }
    }

    /**
     * Cria os lançamentos ausentes das recorrências vigentes do usuário na competência. Deve rodar
     * dentro de uma transação. Retorna quantos lançamentos foram criados.
     */
    public int materializar(Long usuarioId, YearMonth competencia) {
        List<Recorrencia> vigentes = recorrenciaRepository.findByUsuarioIdAndAtivaTrue(usuarioId).stream()
                .filter(r -> podeGerar(r, competencia))
                .toList();
        if (vigentes.isEmpty()) {
            return 0;
        }
        Set<Long> existentes = Set.copyOf(lancamentoRepository.findRecorrenciaIdsComLancamento(
                usuarioId, competencia, vigentes.stream().map(Recorrencia::getId).collect(Collectors.toSet())));
        LocalDateTime agora = LocalDateTime.now(clock);
        List<Lancamento> novos = new ArrayList<>();
        for (Recorrencia r : vigentes) {
            if (!existentes.contains(r.getId())) {
                novos.add(novoLancamento(r, competencia, agora));
            }
        }
        lancamentoRepository.saveAllAndFlush(novos);
        return novos.size();
    }

    private void materializarIsolado(Long usuarioId, YearMonth competencia) {
        for (int tentativa = 1; tentativa <= TENTATIVAS; tentativa++) {
            try {
                transacaoIsolada.executeWithoutResult(status -> materializar(usuarioId, competencia));
                return;
            } catch (DataIntegrityViolationException e) {
                // Outra execução (job ou requisição) materializou ao mesmo tempo: relê e completa o que faltar.
                log.debug("Materialização concorrente do usuário {} em {} (tentativa {})",
                        usuarioId, competencia, tentativa);
            }
        }
    }

    /**
     * Recorrência ativa, dentro do período e com categoria ativa. Categoria inativa não recebe novos
     * lançamentos (RN05), então a recorrência deixa de gerar até a categoria ser reativada.
     */
    private static boolean podeGerar(Recorrencia r, YearMonth competencia) {
        return r.isAtiva() && r.contemCompetencia(competencia) && r.getCategoria().isAtiva();
    }

    private static Lancamento novoLancamento(Recorrencia r, YearMonth competencia, LocalDateTime agora) {
        Lancamento l = new Lancamento();
        l.setUsuario(r.getUsuario());
        l.setCategoria(r.getCategoria());
        l.setTipo(r.getCategoria().getTipo());
        l.setNatureza(r.getNatureza());
        l.setDescricao(r.getDescricao());
        l.setValor(r.getValor());
        l.definirData(r.dataEm(competencia));
        l.setStatus(StatusLancamento.PREVISTO);
        l.setRecorrenciaId(r.getId());
        l.setEditadoManualmente(false);
        l.setCriadoEm(agora);
        l.setAtualizadoEm(agora);
        return l;
    }
}
