package br.com.financas.mapper;

import br.com.financas.dto.response.MetaProgressoResponse;
import br.com.financas.dto.response.MetaResponse;
import br.com.financas.model.entity.Meta;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface MetaMapper {

    @Mapping(source = "meta.id", target = "id")
    @Mapping(source = "meta.nome", target = "nome")
    @Mapping(source = "meta.tipo", target = "tipo")
    @Mapping(source = "meta.percentualAlvo", target = "percentualAlvo")
    @Mapping(source = "meta.valorAlvo", target = "valorAlvo")
    @Mapping(source = "meta.dataAlvo", target = "dataAlvo")
    @Mapping(source = "meta.ativa", target = "ativa")
    @Mapping(source = "progresso", target = "progresso")
    MetaResponse toResponse(Meta meta, MetaProgressoResponse progresso);
}
