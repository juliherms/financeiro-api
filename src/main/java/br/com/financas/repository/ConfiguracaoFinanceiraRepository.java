package br.com.financas.repository;

import br.com.financas.model.entity.ConfiguracaoFinanceira;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfiguracaoFinanceiraRepository extends JpaRepository<ConfiguracaoFinanceira, Long> {

    Optional<ConfiguracaoFinanceira> findByUsuarioId(Long usuarioId);
}
