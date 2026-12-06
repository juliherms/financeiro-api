package br.com.financas.mapper;

import br.com.financas.dto.request.ConfiguracaoRequest;
import br.com.financas.dto.response.ConfiguracaoResponse;
import br.com.financas.model.entity.ConfiguracaoFinanceira;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper
public interface ConfiguracaoMapper {

    @Mapping(source = "incluirReceitasVariaveis", target = "incluirReceitasVariaveisNaProjecao")
    @Mapping(source = "ajusteOtimistaPct", target = "ajusteOtimistaPercentual")
    @Mapping(source = "ajustePessimistaPct", target = "ajustePessimistaPercentual")
    @Mapping(source = "alertaOrcamentoPct", target = "percentualAlertaOrcamento")
    ConfiguracaoResponse toResponse(ConfiguracaoFinanceira configuracao);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "usuario", ignore = true)
    @Mapping(source = "incluirReceitasVariaveisNaProjecao", target = "incluirReceitasVariaveis")
    @Mapping(source = "ajusteOtimistaPercentual", target = "ajusteOtimistaPct")
    @Mapping(source = "ajustePessimistaPercentual", target = "ajustePessimistaPct")
    @Mapping(source = "percentualAlertaOrcamento", target = "alertaOrcamentoPct")
    void atualizar(ConfiguracaoRequest request, @MappingTarget ConfiguracaoFinanceira configuracao);
}
