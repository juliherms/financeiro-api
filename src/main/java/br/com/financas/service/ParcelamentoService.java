package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.request.ParcelamentoRequest;
import br.com.financas.dto.request.QuitacaoRequest;
import br.com.financas.dto.response.LancamentoResponse;
import br.com.financas.dto.response.ParcelamentoDetalheResponse;
import br.com.financas.dto.response.ParcelamentoResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.exception.RegraNegocioException;
import br.com.financas.mapper.LancamentoMapper;
import br.com.financas.mapper.ParcelamentoMapper;
import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Parcelamento;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.StatusParcelamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.ParcelamentoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ParcelamentoService {

    private final ParcelamentoRepository parcelamentoRepository;
    private final LancamentoRepository lancamentoRepository;
    private final CategoriaService categoriaService;
    private final ParcelamentoMapper parcelamentoMapper;
    private final LancamentoMapper lancamentoMapper;
    private final Clock clock;

    public ParcelamentoService(ParcelamentoRepository parcelamentoRepository,
                               LancamentoRepository lancamentoRepository, CategoriaService categoriaService,
                               ParcelamentoMapper parcelamentoMapper, LancamentoMapper lancamentoMapper,
                               Clock clock) {
        this.parcelamentoRepository = parcelamentoRepository;
        this.lancamentoRepository = lancamentoRepository;
        this.categoriaService = categoriaService;
        this.parcelamentoMapper = parcelamentoMapper;
        this.lancamentoMapper = lancamentoMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ParcelamentoResponse> listar(Long usuarioId) {
        return parcelamentoRepository.findByUsuarioIdOrderByIdDesc(usuarioId).stream()
                .map(parcelamentoMapper::toResponse)
                .toList();
    }

    /** RF26. */
    @Transactional(readOnly = true)
    public ParcelamentoDetalheResponse obter(Long usuarioId, Long id) {
        return detalhar(usuarioId, buscar(usuarioId, id));
    }

    /**
     * RF23/RF24: cria o parcelamento e gera os lançamentos restantes (PREVISTO, FIXA), do número da
     * parcela inicial até o total, um por mês a partir da data da primeira parcela a gerar.
     */
    @Transactional
    public ParcelamentoDetalheResponse criar(Long usuarioId, ParcelamentoRequest request) {
        Categoria categoria = categoriaService.buscar(usuarioId, request.categoriaId());
        if (categoria.getTipo() != TipoLancamento.DESPESA) {
            throw new RegraNegocioException("TIPO_INCOMPATIVEL",
                    "Parcelamentos só podem usar categorias de despesa.");
        }
        if (!categoria.isAtiva()) {
            throw new RegraNegocioException("CATEGORIA_INATIVA",
                    "A categoria '" + categoria.getNome() + "' está inativa e não pode receber parcelamentos.");
        }
        int total = request.totalParcelas();
        int inicial = request.parcelaInicial() != null ? request.parcelaInicial() : 1;
        if (inicial > total) {
            throw new RegraNegocioException("PARCELA_INICIAL_INVALIDA",
                    "A parcela inicial não pode ser maior que o total de parcelas.");
        }

        Parcelamento p = new Parcelamento();
        p.setUsuario(categoria.getUsuario());
        p.setCategoria(categoria);
        p.setDescricao(request.descricao().trim());
        p.setValorParcela(Dinheiro.normalizar(request.valorParcela()));
        p.setTotalParcelas(total);
        p.setParcelaInicial(inicial);
        p.setDataPrimeiraParcela(request.dataPrimeiraParcela());
        p.setValorContratado(request.valorContratado() == null ? null : Dinheiro.normalizar(request.valorContratado()));
        p.setStatus(StatusParcelamento.ATIVO);
        p = parcelamentoRepository.save(p);

        LocalDateTime agora = LocalDateTime.now(clock);
        List<Lancamento> parcelas = new ArrayList<>();
        for (int i = 0; i <= total - inicial; i++) {
            int numero = inicial + i;
            Lancamento l = novoLancamento(p, categoria, agora);
            l.setDescricao(p.getDescricao() + " (" + numero + "/" + total + ")");
            l.setValor(p.getValorParcela());
            l.setStatus(StatusLancamento.PREVISTO);
            l.definirData(p.getDataPrimeiraParcela().plusMonths(i));
            l.setNumeroParcela(numero);
            parcelas.add(l);
        }
        lancamentoRepository.saveAll(parcelas);
        return detalhar(usuarioId, p);
    }

    /**
     * RF25: cancela todas as parcelas PREVISTAS e, se informado, cria um lançamento único de quitação
     * (despesa FIXA, para não distorcer a média de variáveis da projeção). Marca o parcelamento como QUITADO.
     */
    @Transactional
    public ParcelamentoDetalheResponse quitar(Long usuarioId, Long id, QuitacaoRequest request) {
        Parcelamento p = buscar(usuarioId, id);
        if (p.getStatus() != StatusParcelamento.ATIVO) {
            throw new RegraNegocioException("PARCELAMENTO_NAO_ATIVO",
                    "Somente parcelamentos ativos podem ser quitados.");
        }
        LocalDateTime agora = LocalDateTime.now(clock);
        for (Lancamento l : lancamentoRepository
                .findByUsuarioIdAndParcelamentoIdOrderByNumeroParcelaAscIdAsc(usuarioId, p.getId())) {
            if (l.getStatus() == StatusLancamento.PREVISTO) {
                l.setStatus(StatusLancamento.CANCELADO);
                l.setAtualizadoEm(agora);
            }
        }
        if (request.valorQuitacao() != null) {
            Lancamento quitacao = novoLancamento(p, p.getCategoria(), agora);
            quitacao.setDescricao(p.getDescricao() + " (quitação)");
            quitacao.setValor(Dinheiro.normalizar(request.valorQuitacao()));
            quitacao.definirData(request.data());
            quitacao.setStatus(request.data().isAfter(LocalDate.now(clock))
                    ? StatusLancamento.PREVISTO : StatusLancamento.REALIZADO);
            lancamentoRepository.save(quitacao);
        }
        p.setStatus(StatusParcelamento.QUITADO);
        parcelamentoRepository.save(p);
        return detalhar(usuarioId, p);
    }

    private ParcelamentoDetalheResponse detalhar(Long usuarioId, Parcelamento p) {
        List<Lancamento> todos = lancamentoRepository
                .findByUsuarioIdAndParcelamentoIdOrderByNumeroParcelaAscIdAsc(usuarioId, p.getId());
        List<Lancamento> parcelas = todos.stream().filter(l -> l.getNumeroParcela() != null).toList();
        Lancamento quitacao = todos.stream().filter(l -> l.getNumeroParcela() == null).findFirst().orElse(null);

        int pagas = (int) parcelas.stream().filter(l -> l.getStatus() == StatusLancamento.REALIZADO).count();
        int restantes = (int) parcelas.stream().filter(l -> l.getStatus() == StatusLancamento.PREVISTO).count();
        BigDecimal valorPago = todos.stream()
                .filter(l -> l.getStatus() == StatusLancamento.REALIZADO)
                .map(Lancamento::getValor)
                .reduce(Dinheiro.ZERO, BigDecimal::add);
        BigDecimal saldoDevedor = Dinheiro.normalizar(p.getValorParcela().multiply(BigDecimal.valueOf(restantes)));
        LocalDate ultima = parcelas.stream().map(Lancamento::getData).max(Comparator.naturalOrder()).orElse(null);

        List<LancamentoResponse> parcelasResponse = parcelas.stream().map(lancamentoMapper::toResponse).toList();
        return new ParcelamentoDetalheResponse(parcelamentoMapper.toResponse(p), pagas, restantes,
                Dinheiro.normalizar(valorPago), saldoDevedor, ultima, parcelasResponse,
                quitacao == null ? null : lancamentoMapper.toResponse(quitacao));
    }

    private Lancamento novoLancamento(Parcelamento p, Categoria categoria, LocalDateTime agora) {
        Lancamento l = new Lancamento();
        l.setUsuario(p.getUsuario());
        l.setCategoria(categoria);
        l.setTipo(TipoLancamento.DESPESA);
        l.setNatureza(Natureza.FIXA);
        l.setParcelamentoId(p.getId());
        l.setEditadoManualmente(false);
        l.setCriadoEm(agora);
        l.setAtualizadoEm(agora);
        return l;
    }

    private Parcelamento buscar(Long usuarioId, Long id) {
        return parcelamentoRepository.findByIdAndUsuarioId(id, usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Parcelamento não encontrado."));
    }
}
