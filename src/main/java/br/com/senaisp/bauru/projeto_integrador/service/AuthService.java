package br.com.senaisp.bauru.projeto_integrador.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.UsuarioRepository;
import jakarta.servlet.http.HttpSession;

@Service
public class AuthService {

	public static final String ATRIBUTO_SESSAO = "usuarioId";

	private final UsuarioRepository repository;
	private final SenhaService senhas;

	public AuthService(UsuarioRepository repository, SenhaService senhas) {
		this.repository = repository;
		this.senhas = senhas;
	}

	public Usuario autenticar(String email, String senha) {
		Usuario u = email == null ? null
				: repository.findByEmailIgnoreCaseAndExcluidoFalse(email.trim()).orElse(null);
		if (u == null || !senhas.confere(senha, u.getSenhaHash())) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
					"E-mail ou senha incorretos. Confira os dados ou crie uma conta.");
		}
		return u;
	}

	/** Usuário logado na sessão. Recarrega do banco, então mudanças de perfil valem na hora. */
	public Usuario exigirLogin(HttpSession session) {
		Object id = session == null ? null : session.getAttribute(ATRIBUTO_SESSAO);
		if (id instanceof Long uid) {
			Usuario u = repository.findById(uid).orElse(null);
			if (u != null && !u.isExcluido()) {
				return u;
			}
		}
		throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sessão expirada. Entre novamente.");
	}
}
