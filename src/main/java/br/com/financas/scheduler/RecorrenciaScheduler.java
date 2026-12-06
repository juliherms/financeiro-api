package br.com.financas.scheduler;

import br.com.financas.service.MaterializacaoRecorrenciaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job diário (01:00, no fuso configurado) que materializa as recorrências (RF19). */
@Component
public class RecorrenciaScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecorrenciaScheduler.class);

    private final MaterializacaoRecorrenciaService materializacao;

    public RecorrenciaScheduler(MaterializacaoRecorrenciaService materializacao) {
        this.materializacao = materializacao;
    }

    @Scheduled(cron = "0 0 1 * * *", zone = "${financas.timezone}")
    public void materializarRecorrencias() {
        log.info("Iniciando materialização diária de recorrências");
        materializacao.materializarTodos();
        log.info("Materialização diária de recorrências concluída");
    }
}
