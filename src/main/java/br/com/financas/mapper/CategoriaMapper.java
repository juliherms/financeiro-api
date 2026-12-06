package br.com.financas.mapper;

import br.com.financas.dto.response.CategoriaResponse;
import br.com.financas.model.entity.Categoria;
import org.mapstruct.Mapper;

@Mapper
public interface CategoriaMapper {

    CategoriaResponse toResponse(Categoria categoria);
}
