package br.com.senaisp.bauru.projeto_integrador.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.service.AuthService;
import br.com.senaisp.bauru.projeto_integrador.service.Serializador;
import br.com.senaisp.bauru.projeto_integrador.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/** Login, cadastro público, logout e dados da sessão. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService auth;
	private final UsuarioService usuarios;
	private final Serializador serializador;

	public AuthController(AuthService auth, UsuarioService usuarios, Serializador serializador) {
		this.auth = auth;
		this.usuarios = usuarios;
		this.serializador = serializador;
	}

	@PostMapping("/login")
	public Map<String, Object> login(@RequestBody Map<String, Object> corpo, HttpServletRequest request) {
		Usuario u = auth.autenticar(String.valueOf(corpo.getOrDefault("email", "")),
				String.valueOf(corpo.getOrDefault("password", "")));
		HttpSession antiga = request.getSession(false);
		if (antiga != null) {
			antiga.invalidate(); // evita fixação de sessão
		}
		request.getSession(true).setAttribute(AuthService.ATRIBUTO_SESSAO, u.getId());
		return serializador.usuario(u);
	}

	@PostMapping("/registrar")
	@ResponseStatus(HttpStatus.CREATED)
	public Map<String, Object> registrar(@RequestBody Map<String, Object> corpo) {
		return serializador.usuario(usuarios.registrar(corpo));
	}

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void logout(HttpSession session) {
		session.invalidate();
	}

	@GetMapping("/me")
	public Map<String, Object> me(HttpSession session) {
		return serializador.usuario(auth.exigirLogin(session));
	}
}
