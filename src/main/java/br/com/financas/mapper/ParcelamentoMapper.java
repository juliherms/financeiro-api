package br.com.financas.mapper;

import br.com.financas.dto.response.ParcelamentoResponse;
import br.com.financas.model.entity.Parcelamento;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ParcelamentoMapper {

    @Mapping(source = "categoria.id", target = "categoriaId")
    @Mapping(source = "categoria.nome", target = "categoriaNome")
    ParcelamentoResponse toResponse(Parcelamento parcelamento);
}
