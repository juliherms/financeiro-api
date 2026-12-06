package br.com.financas.repository;

import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LancamentoRepository extends JpaRepository<Lancamento, Long>, JpaSpecificationExecutor<Lancamento> {

    @EntityGraph(attributePaths = "categoria")
    Optional<Lancamento> findByIdAndUsuarioId(Long id, Long usuarioId);

    @Override
    @EntityGraph(attributePaths = "categoria")
    Page<Lancamento> findAll(Specification<Lancamento> spec, Pageable pageable);

    /** Lançamentos da recorrência com a competência dada ou posterior, em um status (RF21/RF22). */
    @EntityGraph(attributePaths = "categoria")
    List<Lancamento> findByUsuarioIdAndRecorrenciaIdAndStatusAndCompetenciaGreaterThanEqual(
            Long usuarioId, Long recorrenciaId, StatusLancamento status, YearMonth competencia);

    /** Ids de recorrências que já possuem lançamento na competência (idempotência da materialização). */
    @Query("select l.recorrenciaId from Lancamento l "
            + "where l.usuario.id = :usuarioId and l.competencia = :competencia and l.recorrenciaId in :ids")
    List<Long> findRecorrenciaIdsComLancamento(@Param("usuarioId") Long usuarioId,
                                               @Param("competencia") YearMonth competencia,
                                               @Param("ids") Collection<Long> ids);

    boolean existsByRecorrenciaIdAndCompetencia(Long recorrenciaId, YearMonth competencia);

    @EntityGraph(attributePaths = "categoria")
    List<Lancamento> findByUsuarioIdAndParcelamentoIdOrderByNumeroParcelaAscIdAsc(Long usuarioId, Long parcelamentoId);

    /**
     * Totais por competência × tipo × natureza × status no intervalo [de, ate]. Ignora CANCELADO (RN03)
     * e filtra pelo usuário (RN04). A agregação é feita no banco.
     */
    @Query("select new br.com.financas.repository.TotalPorCompetencia("
            + "l.competencia, l.tipo, l.natureza, l.status, sum(l.valor)) "
            + "from Lancamento l "
            + "where l.usuario.id = :usuarioId and l.competencia between :de and :ate "
            + "and l.status <> br.com.financas.model.enums.StatusLancamento.CANCELADO "
            + "group by l.competencia, l.tipo, l.natureza, l.status")
    List<TotalPorCompetencia> somarPorCompetencia(@Param("usuarioId") Long usuarioId,
                                                  @Param("de") YearMonth de,
                                                  @Param("ate") YearMonth ate);

    /** Totais por tipo no intervalo [de, ate] (base do saldo acumulado). Ignora CANCELADO. */
    @Query("select new br.com.financas.repository.TotalPorTipo(l.tipo, sum(l.valor)) "
            + "from Lancamento l "
            + "where l.usuario.id = :usuarioId and l.competencia between :de and :ate "
            + "and l.status <> br.com.financas.model.enums.StatusLancamento.CANCELADO "
            + "group by l.tipo")
    List<TotalPorTipo> somarPorTipo(@Param("usuarioId") Long usuarioId,
                                    @Param("de") YearMonth de,
                                    @Param("ate") YearMonth ate);

    /** Totais por categoria (e natureza do lançamento) em uma competência. Ignora CANCELADO. */
    @Query("select new br.com.financas.repository.TotalPorCategoria("
            + "c.id, c.nome, l.tipo, l.natureza, sum(l.valor)) "
            + "from Lancamento l join l.categoria c "
            + "where l.usuario.id = :usuarioId and l.competencia = :competencia "
            + "and l.status <> br.com.financas.model.enums.StatusLancamento.CANCELADO "
            + "group by c.id, c.nome, l.tipo, l.natureza")
    List<TotalPorCategoria> somarPorCategoria(@Param("usuarioId") Long usuarioId,
                                              @Param("competencia") YearMonth competencia);

    /** Variáveis (todas as situações exceto CANCELADO) por categoria × tipo × competência em [de, ate]. */
    @Query("select new br.com.financas.repository.TotalVariavelCategoria("
            + "l.categoria.id, l.competencia, l.tipo, sum(l.valor)) "
            + "from Lancamento l "
            + "where l.usuario.id = :usuarioId and l.competencia between :de and :ate "
            + "and l.natureza = br.com.financas.model.enums.Natureza.VARIAVEL "
            + "and l.status <> br.com.financas.model.enums.StatusLancamento.CANCELADO "
            + "group by l.categoria.id, l.competencia, l.tipo")
    List<TotalVariavelCategoria> somarVariaveisPorCategoria(@Param("usuarioId") Long usuarioId,
                                                            @Param("de") YearMonth de,
                                                            @Param("ate") YearMonth ate);

    /** Variáveis somente REALIZADAS por categoria × tipo × competência em [de, ate] (base das médias). */
    @Query("select new br.com.financas.repository.TotalVariavelCategoria("
            + "l.categoria.id, l.competencia, l.tipo, sum(l.valor)) "
            + "from Lancamento l "
            + "where l.usuario.id = :usuarioId and l.competencia between :de and :ate "
            + "and l.natureza = br.com.financas.model.enums.Natureza.VARIAVEL "
            + "and l.status = br.com.financas.model.enums.StatusLancamento.REALIZADO "
            + "group by l.categoria.id, l.competencia, l.tipo")
    List<TotalVariavelCategoria> somarVariaveisRealizadasPorCategoria(@Param("usuarioId") Long usuarioId,
                                                                      @Param("de") YearMonth de,
                                                                      @Param("ate") YearMonth ate);

    /** Pares (recorrência, competência) já materializados em [de, ate], inclusive cancelados. */
    @Query("select new br.com.financas.repository.RecorrenciaCompetencia(l.recorrenciaId, l.competencia) "
            + "from Lancamento l "
            + "where l.usuario.id = :usuarioId and l.recorrenciaId is not null "
            + "and l.competencia between :de and :ate")
    List<RecorrenciaCompetencia> findRecorrenciaCompetencias(@Param("usuarioId") Long usuarioId,
                                                             @Param("de") YearMonth de,
                                                             @Param("ate") YearMonth ate);

    /** Despesas (não canceladas) de categorias marcadas como dívida em uma competência; {@code null} se não houver. */
    @Query("select sum(l.valor) from Lancamento l join l.categoria c "
            + "where l.usuario.id = :usuarioId and l.competencia = :competencia "
            + "and l.tipo = br.com.financas.model.enums.TipoLancamento.DESPESA and c.divida = true "
            + "and l.status <> br.com.financas.model.enums.StatusLancamento.CANCELADO")
    BigDecimal somarDespesasDeDividas(@Param("usuarioId") Long usuarioId, @Param("competencia") YearMonth competencia);

    /** Lançamentos de um tipo e situação com data anterior à informada (base do alerta de vencidos). */
    List<Lancamento> findByUsuarioIdAndTipoAndStatusAndDataBeforeOrderByDataAscIdAsc(
            Long usuarioId, TipoLancamento tipo, StatusLancamento status, LocalDate data);
}
