package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.request.MetaRequest;
import br.com.financas.dto.response.MesProjetadoResponse;
import br.com.financas.dto.response.MetaProgressoResponse;
import br.com.financas.dto.response.MetaResponse;
import br.com.financas.dto.response.ProjecaoResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.MetaMapper;
import br.com.financas.model.entity.Meta;
import br.com.financas.model.enums.Cenario;
import br.com.financas.model.enums.SituacaoMeta;
import br.com.financas.model.enums.TipoMeta;
import br.com.financas.repository.MetaRepository;
import br.com.financas.repository.UsuarioRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Metas financeiras (RF36/RF37). O progresso é calculado na leitura:
 * <ul>
 *   <li>TAXA_POUPANCA — taxa real do mês corrente (saldo do mês ÷ receitas, REALIZADO + PREVISTO) vs. alvo;</li>
 *   <li>VALOR_ACUMULADO — saldo acumulado até o mês corrente ÷ alvo; a competência prevista é o primeiro mês
 *       do cenário BASE da projeção com acumulado ≥ alvo (o próprio mês corrente se já atingida).</li>
 * </ul>
 * Metas inativas não têm progresso.
 */
@Service
public class MetaService {

    private final MetaRepository metaRepository;
    private final UsuarioRepository usuarioRepository;
    private final ProjecaoService projecaoService;
    private final SaldoService saldoService;
    private final MetaMapper mapper;
    private final Clock clock;

    public MetaService(MetaRepository metaRepository, UsuarioRepository usuarioRepository,
                       ProjecaoService projecaoService, SaldoService saldoService, MetaMapper mapper, Clock clock) {
        this.metaRepository = metaRepository;
        this.usuarioRepository = usuarioRepository;
        this.projecaoService = projecaoService;
        this.saldoService = saldoService;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<MetaResponse> listar(Long usuarioId) {
        return listar(usuarioId, null);
    }

    /** Lista com progresso, reaproveitando uma projeção já calculada (evita recalcular em alertas). */
    @Transactional(readOnly = true)
    public List<MetaResponse> listar(Long usuarioId, ProjecaoResponse projecaoExistente) {
        List<Meta> metas = metaRepository.findByUsuarioIdOrderByNomeAscIdAsc(usuarioId);
        Avaliador avaliador = new Avaliador(usuarioId, projecaoExistente);
        return metas.stream().map(m -> mapper.toResponse(m, avaliador.progresso(m))).toList();
    }

    @Transactional
    public MetaResponse criar(Long usuarioId, MetaRequest request) {
        validar(request);
        Meta meta = new Meta();
        meta.setUsuario(usuarioRepository.getReferenceById(usuarioId));
        aplicar(meta, request);
        meta.setAtiva(request.ativa() == null || request.ativa());
        return resposta(usuarioId, metaRepository.save(meta));
    }

    @Transactional
    public MetaResponse atualizar(Long usuarioId, Long id, MetaRequest request) {
        validar(request);
        Meta meta = buscar(usuarioId, id);
        aplicar(meta, request);
        if (request.ativa() != null) {
            meta.setAtiva(request.ativa());
        }
        return resposta(usuarioId, meta);
    }

    @Transactional
    public void remover(Long usuarioId, Long id) {
        metaRepository.delete(buscar(usuarioId, id));
    }

    private MetaResponse resposta(Long usuarioId, Meta meta) {
        return mapper.toResponse(meta, new Avaliador(usuarioId, null).progresso(meta));
    }

    private Meta buscar(Long usuarioId, Long id) {
        return metaRepository.findByIdAndUsuarioId(id, usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Meta não encontrada."));
    }

    private static void validar(MetaRequest request) {
        if (request.tipo() == TipoMeta.TAXA_POUPANCA && request.percentualAlvo() == null) {
            throw new RegraNegocioException("PERCENTUAL_ALVO_OBRIGATORIO",
                    "Meta de taxa de poupança exige o percentual alvo.");
        }
        if (request.tipo() == TipoMeta.VALOR_ACUMULADO && request.valorAlvo() == null) {
            throw new RegraNegocioException("VALOR_ALVO_OBRIGATORIO", "Meta de valor acumulado exige o valor alvo.");
        }
    }

    /** Guarda só os campos do tipo da meta; os do outro tipo são descartados. */
    private static void aplicar(Meta meta, MetaRequest request) {
        meta.setNome(request.nome().trim());
        meta.setTipo(request.tipo());
        boolean taxa = request.tipo() == TipoMeta.TAXA_POUPANCA;
        meta.setPercentualAlvo(taxa ? Dinheiro.normalizar(request.percentualAlvo()) : null);
        meta.setValorAlvo(taxa ? null : Dinheiro.normalizar(request.valorAlvo()));
        meta.setDataAlvo(taxa ? null : request.dataAlvo());
    }

    /** Calcula o progresso das metas de um usuário, carregando saldos e projeção só quando necessário. */
    private final class Avaliador {
        private final Long usuarioId;
        private final YearMonth atual = YearMonth.now(clock);
        private ProjecaoResponse projecao;
        private SaldoService.MovimentoMensal movimento;
        private BigDecimal saldoAtual;

        Avaliador(Long usuarioId, ProjecaoResponse projecao) {
            this.usuarioId = usuarioId;
            this.projecao = projecao;
        }

        MetaProgressoResponse progresso(Meta meta) {
            if (!meta.isAtiva()) {
                return null;
            }
            return meta.getTipo() == TipoMeta.TAXA_POUPANCA ? taxaDePoupanca(meta) : valorAcumulado(meta);
        }

        private MetaProgressoResponse taxaDePoupanca(Meta meta) {
            if (movimento == null) {
                movimento = saldoService.movimentoPorMes(usuarioId, atual, atual).get(atual);
            }
            BigDecimal taxa = Dinheiro.percentual(movimento.saldoMes(), movimento.receitas().total());
            BigDecimal alvo = meta.getPercentualAlvo();
            boolean atingida = taxa != null && taxa.compareTo(alvo) >= 0;
            return new MetaProgressoResponse(atual, taxa, null,
                    taxa == null ? null : Dinheiro.percentual(taxa, alvo), atingida, null, null);
        }

        private MetaProgressoResponse valorAcumulado(Meta meta) {
            if (saldoAtual == null) {
                saldoAtual = saldoService.saldoAcumulado(usuarioId, atual);
            }
            BigDecimal alvo = meta.getValorAlvo();
            boolean atingida = saldoAtual.compareTo(alvo) >= 0;
            YearMonth prevista = atingida ? atual : primeiroMesComAcumuladoAte(alvo);
            return new MetaProgressoResponse(atual, null, saldoAtual, Dinheiro.percentual(saldoAtual, alvo),
                    atingida, prevista, situacao(meta, prevista));
        }

        private YearMonth primeiroMesComAcumuladoAte(BigDecimal alvo) {
            if (projecao == null) {
                projecao = projecaoService.projetar(usuarioId, null);
            }
            return projecao.cenarios().get(Cenario.BASE).stream()
                    .filter(m -> m.saldoAcumulado().compareTo(alvo) >= 0)
                    .map(MesProjetadoResponse::competencia)
                    .findFirst().orElse(null);
        }

        /** RF37: sem data prevista no horizonte → INATINGIVEL; prevista depois da data alvo → ATRASADA. */
        private SituacaoMeta situacao(Meta meta, YearMonth prevista) {
            if (prevista == null) {
                return SituacaoMeta.INATINGIVEL_NO_HORIZONTE;
            }
            if (meta.getDataAlvo() != null && prevista.isAfter(YearMonth.from(meta.getDataAlvo()))) {
                return SituacaoMeta.ATRASADA;
            }
            return SituacaoMeta.NO_PRAZO;
        }
    }
}
