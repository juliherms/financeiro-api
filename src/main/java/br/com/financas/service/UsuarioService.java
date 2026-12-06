package br.com.financas.service;

import br.com.financas.dto.response.UsuarioResponse;
import br.com.financas.exception.RecursoNaoEncontradoException;
import br.com.financas.mapper.UsuarioMapper;
import br.com.financas.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final UsuarioMapper mapper;

    public UsuarioService(UsuarioRepository usuarioRepository, UsuarioMapper mapper) {
        this.usuarioRepository = usuarioRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public UsuarioResponse obter(Long usuarioId) {
        return usuarioRepository.findById(usuarioId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado."));
    }
}
