package br.com.financas.service;

import br.com.financas.config.Dinheiro;
import br.com.financas.dto.request.ConfiguracaoRequest;
import br.com.financas.dto.response.ConfiguracaoResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.mapper.ConfiguracaoMapper;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import br.com.financas.model.entity.Usuario;
import br.com.financas.repository.ConfiguracaoFinanceiraRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConfiguracaoService {

    private final ConfiguracaoFinanceiraRepository repository;
    private final ConfiguracaoMapper mapper;
    private final Clock clock;

    public ConfiguracaoService(ConfiguracaoFinanceiraRepository repository, ConfiguracaoMapper mapper, Clock clock) {
        this.repository = repository;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** RF04: configuração padrão criada no cadastro (PRD §4.8). */
    @Transactional
    public ConfiguracaoFinanceira criarPadrao(Usuario usuario) {
        ConfiguracaoFinanceira c = new ConfiguracaoFinanceira();
        c.setUsuario(usuario);
        c.setSaldoInicial(Dinheiro.ZERO);
        c.setCompetenciaSaldoInicial(YearMonth.now(clock));
        c.setMesesMediaVariaveis(3);
        c.setHorizonteProjecaoMeses(12);
        c.setIncluirReceitasVariaveis(false);
        c.setAjusteOtimistaPct(BigDecimal.valueOf(10).setScale(2));
        c.setAjustePessimistaPct(BigDecimal.valueOf(15).setScale(2));
        c.setAlertaOrcamentoPct(BigDecimal.valueOf(80).setScale(2));
        return repository.save(c);
    }

    @Transactional(readOnly = true)
    public ConfiguracaoResponse obter(Long usuarioId) {
        return mapper.toResponse(buscar(usuarioId));
    }

    @Transactional
    public ConfiguracaoResponse atualizar(Long usuarioId, ConfiguracaoRequest request) {
        ConfiguracaoFinanceira c = buscar(usuarioId);
        mapper.atualizar(request, c);
        c.setSaldoInicial(Dinheiro.normalizar(c.getSaldoInicial()));
        c.setAjusteOtimistaPct(Dinheiro.normalizar(c.getAjusteOtimistaPct()));
        c.setAjustePessimistaPct(Dinheiro.normalizar(c.getAjustePessimistaPct()));
        c.setAlertaOrcamentoPct(Dinheiro.normalizar(c.getAlertaOrcamentoPct()));
        return mapper.toResponse(repository.save(c));
    }

    private ConfiguracaoFinanceira buscar(Long usuarioId) {
        return repository.findByUsuarioId(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Configuração financeira não encontrada."));
    }
}
