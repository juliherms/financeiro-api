package br.com.financas.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import br.com.financas.service.MaterializacaoRecorrenciaService;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

@ExtendWith(MockitoExtension.class)
class RecorrenciaSchedulerTest {

    @Mock MaterializacaoRecorrenciaService materializacao;

    @Test
    void jobDelegaParaAMaterializacaoDeTodosOsUsuarios() {
        new RecorrenciaScheduler(materializacao).materializarRecorrencias();

        verify(materializacao).materializarTodos();
    }

    @Test
    void jobRodaTodoDiaAs01hNoFusoConfigurado() throws Exception {
        Method metodo = RecorrenciaScheduler.class.getMethod("materializarRecorrencias");

        Scheduled agendamento = metodo.getAnnotation(Scheduled.class);

        assertThat(agendamento.cron()).isEqualTo("0 0 1 * * *");
        assertThat(agendamento.zone()).isEqualTo("${financas.timezone}");
    }
}
