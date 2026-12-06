package br.com.financas.mapper;

import br.com.financas.dto.response.LancamentoResponse;
import br.com.financas.model.entity.Lancamento;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface LancamentoMapper {

    @Mapping(source = "categoria.id", target = "categoriaId")
    @Mapping(source = "categoria.nome", target = "categoriaNome")
    LancamentoResponse toResponse(Lancamento lancamento);
}
