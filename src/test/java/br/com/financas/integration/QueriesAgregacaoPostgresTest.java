package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.financas.model.entity.Categoria;
import br.com.financas.model.entity.Lancamento;
import br.com.financas.model.entity.Recorrencia;
import br.com.financas.model.entity.Usuario;
import br.com.financas.model.enums.Natureza;
import br.com.financas.model.enums.StatusLancamento;
import br.com.financas.model.enums.TipoLancamento;
import br.com.financas.repository.CategoriaRepository;
import br.com.financas.repository.LancamentoRepository;
import br.com.financas.repository.RecorrenciaCompetencia;
import br.com.financas.repository.RecorrenciaRepository;
import br.com.financas.repository.TotalPorCategoria;
import br.com.financas.repository.TotalPorCompetencia;
import br.com.financas.repository.TotalPorTipo;
import br.com.financas.repository.TotalVariavelCategoria;
import br.com.financas.repository.UsuarioRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Executa, contra PostgreSQL 16 real e com dados, as queries de agregação das Fases 4–6
 * (enum literal em JPQL, between sobre CHAR(7), agrupamentos, soma de dívidas, isolamento por usuário).
 * Ignorado sem Docker.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class QueriesAgregacaoPostgresTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    static final YearMonth JAN = YearMonth.of(2026, 1);
    static final YearMonth FEV = YearMonth.of(2026, 2);
    static final YearMonth MAR = YearMonth.of(2026, 3);

    @Autowired UsuarioRepository usuarios;
    @Autowired CategoriaRepository categorias;
    @Autowired LancamentoRepository lancamentos;
    @Autowired RecorrenciaRepository recorrencias;

    Usuario a;
    Usuario b;
    Categoria salario;
    Categoria mercado;
    Categoria cartao;
    Long recA;

    @BeforeEach
    void dados() {
        a = usuario();
        b = usuario();
        salario = categoria(a, "Salário", TipoLancamento.RECEITA, Natureza.FIXA, false);
        mercado = categoria(a, "Mercado", TipoLancamento.DESPESA, Natureza.VARIAVEL, false);
        cartao = categoria(a, "Cartão", TipoLancamento.DESPESA, Natureza.FIXA, true);
        recA = recorrencia(a, cartao).getId();
        Categoria deB = categoria(b, "Mercado", TipoLancamento.DESPESA, Natureza.VARIAVEL, false);
        Long recB = recorrencia(b, deB).getId();

        lanc(a, salario, "5000.00", JAN, Natureza.FIXA, StatusLancamento.REALIZADO, null);
        lanc(a, mercado, "300.00", JAN, Natureza.VARIAVEL, StatusLancamento.REALIZADO, null);
        lanc(a, mercado, "200.00", JAN, Natureza.VARIAVEL, StatusLancamento.PREVISTO, null);
        lanc(a, mercado, "999.00", JAN, Natureza.VARIAVEL, StatusLancamento.CANCELADO, null);
        lanc(a, mercado, "100.00", FEV, Natureza.VARIAVEL, StatusLancamento.REALIZADO, null);
        lanc(a, cartao, "700.00", JAN, Natureza.FIXA, StatusLancamento.REALIZADO, recA);
        lanc(a, cartao, "50.00", MAR, Natureza.FIXA, StatusLancamento.PREVISTO, recA);
        lanc(b, deB, "12345.00", JAN, Natureza.VARIAVEL, StatusLancamento.REALIZADO, recB);
        lancamentos.flush();
    }

    @Test
    void somarPorCompetenciaAgrupaIgnoraCanceladoEIsolaUsuario() {
        List<TotalPorCompetencia> r = lancamentos.somarPorCompetencia(a.getId(), JAN, FEV);

        assertThat(r).hasSize(5); // JAN: salário, mercado real, mercado prev, cartão; FEV: mercado
        assertThat(total(r, JAN, TipoLancamento.DESPESA, StatusLancamento.REALIZADO, Natureza.VARIAVEL))
                .isEqualByComparingTo("300.00");
        assertThat(total(r, JAN, TipoLancamento.DESPESA, StatusLancamento.PREVISTO, Natureza.VARIAVEL))
                .isEqualByComparingTo("200.00");
        assertThat(r).noneMatch(t -> t.status() == StatusLancamento.CANCELADO);
        assertThat(r).noneMatch(t -> t.competencia().equals(MAR));
        assertThat(r).noneMatch(t -> t.total().compareTo(new BigDecimal("12345.00")) == 0);
    }

    @Test
    void somarPorTipoNoIntervalo() {
        List<TotalPorTipo> r = lancamentos.somarPorTipo(a.getId(), JAN, MAR);

        assertThat(r).hasSize(2);
        assertThat(r.stream().filter(t -> t.tipo() == TipoLancamento.RECEITA).findFirst().orElseThrow().total())
                .isEqualByComparingTo("5000.00");
        // 300 + 200 + 100 + 700 + 50 (cancelado fora)
        assertThat(r.stream().filter(t -> t.tipo() == TipoLancamento.DESPESA).findFirst().orElseThrow().total())
                .isEqualByComparingTo("1350.00");
    }

    @Test
    void somarPorCategoriaEmUmaCompetencia() {
        List<TotalPorCategoria> r = lancamentos.somarPorCategoria(a.getId(), JAN);

        assertThat(r).hasSize(3);
        TotalPorCategoria m = r.stream().filter(t -> t.categoriaId().equals(mercado.getId())).findFirst().orElseThrow();
        assertThat(m.nome()).isEqualTo("Mercado");
        assertThat(m.total()).isEqualByComparingTo("500.00");
    }

    @Test
    void somarVariaveisPorCategoriaEVariaveisRealizadas() {
        List<TotalVariavelCategoria> todas = lancamentos.somarVariaveisPorCategoria(a.getId(), JAN, MAR);
        List<TotalVariavelCategoria> realizadas = lancamentos.somarVariaveisRealizadasPorCategoria(a.getId(), JAN, MAR);

        assertThat(todas).hasSize(2); // mercado JAN (500) e FEV (100); cartão é FIXA
        assertThat(todas).allMatch(t -> t.categoriaId().equals(mercado.getId()));
        assertThat(todas.stream().filter(t -> t.competencia().equals(JAN)).findFirst().orElseThrow().total())
                .isEqualByComparingTo("500.00");
        assertThat(realizadas.stream().filter(t -> t.competencia().equals(JAN)).findFirst().orElseThrow().total())
                .isEqualByComparingTo("300.00");
    }

    @Test
    void recorrenciaCompetenciasEDividas() {
        List<RecorrenciaCompetencia> pares = lancamentos.findRecorrenciaCompetencias(a.getId(), JAN, MAR);
        assertThat(pares).containsExactlyInAnyOrder(
                new RecorrenciaCompetencia(recA, JAN), new RecorrenciaCompetencia(recA, MAR));

        assertThat(lancamentos.somarDespesasDeDividas(a.getId(), JAN)).isEqualByComparingTo("700.00");
        assertThat(lancamentos.somarDespesasDeDividas(a.getId(), FEV)).isNull();
        assertThat(lancamentos.somarDespesasDeDividas(b.getId(), JAN)).isNull();
    }

    private static BigDecimal total(List<TotalPorCompetencia> r, YearMonth c, TipoLancamento t,
                                    StatusLancamento s, Natureza n) {
        return r.stream().filter(x -> x.competencia().equals(c) && x.tipo() == t && x.status() == s
                && x.natureza() == n).findFirst().orElseThrow().total();
    }

    private Recorrencia recorrencia(Usuario u, Categoria c) {
        Recorrencia r = new Recorrencia();
        r.setUsuario(u);
        r.setCategoria(c);
        r.setNatureza(Natureza.FIXA);
        r.setDescricao("rec");
        r.setValor(new BigDecimal("10.00"));
        r.setDiaVencimento(10);
        r.setCompetenciaInicio(JAN);
        return recorrencias.save(r);
    }

    private Usuario usuario() {
        Usuario u = new Usuario();
        u.setNome("Teste");
        u.setEmail("u-" + UUID.randomUUID() + "@exemplo.com");
        u.setSenhaHash("x".repeat(60));
        u.setCriadoEm(LocalDateTime.now());
        return usuarios.save(u);
    }

    private Categoria categoria(Usuario u, String nome, TipoLancamento tipo, Natureza nat, boolean divida) {
        Categoria c = new Categoria();
        c.setUsuario(u);
        c.setNome(nome);
        c.setTipo(tipo);
        c.setNaturezaPadrao(nat);
        c.setDivida(divida);
        return categorias.save(c);
    }

    private void lanc(Usuario u, Categoria c, String valor, YearMonth comp, Natureza nat,
                      StatusLancamento st, Long recorrenciaId) {
        Lancamento l = new Lancamento();
        l.setUsuario(u);
        l.setCategoria(c);
        l.setTipo(c.getTipo());
        l.setNatureza(nat);
        l.setDescricao("l");
        l.setValor(new BigDecimal(valor));
        l.definirData(LocalDate.of(comp.getYear(), comp.getMonth(), 10));
        l.setStatus(st);
        l.setRecorrenciaId(recorrenciaId);
        l.setCriadoEm(LocalDateTime.now());
        l.setAtualizadoEm(LocalDateTime.now());
        lancamentos.save(l);
    }
}
