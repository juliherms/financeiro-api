package br.com.financas.mapper;

import br.com.financas.dto.response.UsuarioResponse;
import br.com.financas.model.entity.Usuario;
import org.mapstruct.Mapper;

@Mapper
public interface UsuarioMapper {

    UsuarioResponse toResponse(Usuario usuario);
}
