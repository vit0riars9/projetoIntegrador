package br.com.senaisp.bauru.projeto_integrador.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import br.com.senaisp.bauru.projeto_integrador.model.Usuario;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

	Optional<Usuario> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCaseOrUsernameIgnoreCase(String email, String username);

	boolean existsByPerfil(String perfil);

	List<Usuario> findAllByOrderByIdAsc();
}
