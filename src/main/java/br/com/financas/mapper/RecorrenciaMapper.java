package br.com.financas.mapper;

import br.com.financas.dto.response.RecorrenciaResponse;
import br.com.financas.model.entity.Recorrencia;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface RecorrenciaMapper {

    @Mapping(source = "categoria.id", target = "categoriaId")
    @Mapping(source = "categoria.nome", target = "categoriaNome")
    RecorrenciaResponse toResponse(Recorrencia recorrencia);
}
