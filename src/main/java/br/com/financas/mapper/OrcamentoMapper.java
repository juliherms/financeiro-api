package br.com.financas.mapper;

import br.com.financas.dto.response.OrcamentoResponse;
import br.com.financas.model.entity.Orcamento;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface OrcamentoMapper {

    @Mapping(source = "categoria.id", target = "categoriaId")
    @Mapping(source = "categoria.nome", target = "categoriaNome")
    OrcamentoResponse toResponse(Orcamento orcamento);
}
