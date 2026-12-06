package br.com.senaisp.bauru.projeto_integrador.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.service.AuthService;
import br.com.senaisp.bauru.projeto_integrador.service.LixeiraService;
import br.com.senaisp.bauru.projeto_integrador.service.RegistroService;
import br.com.senaisp.bauru.projeto_integrador.service.Serializador;
import br.com.senaisp.bauru.projeto_integrador.service.UsuarioService;
import jakarta.servlet.http.HttpSession;

/**
 * API do fluxo de desenvolvimento de produtos. Todas as rotas exigem login (sessão) e as regras
 * de permissão são verificadas nos serviços.
 */
@RestController
@RequestMapping("/api")
public class RegistroController {

	private final AuthService auth;
	private final RegistroService registros;
	private final UsuarioService usuarios;
	private final LixeiraService lixeira;
	private final Serializador serializador;

	public RegistroController(AuthService auth, RegistroService registros, UsuarioService usuarios,
			LixeiraService lixeira, Serializador serializador) {
		this.auth = auth;
		this.registros = registros;
		this.usuarios = usuarios;
		this.lixeira = lixeira;
		this.serializador = serializador;
	}

	/** GET /api/registros : os módulos que o usuário pode ver, em um único carregamento. */
	@GetMapping("/registros")
	public Map<String, Object> estado(HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		Map<String, Object> saida = new LinkedHashMap<>();
		for (Modulo m : Modulo.values()) {
			saida.put(m.getChave(), registros.listarPara(m, u).stream().map(r -> serializador.registro(r, u)).toList());
		}
		saida.put("usuarios", u.isAdmin() ? usuarios.listar().stream().map(serializador::usuario).toList() : List.of());
		saida.put("lixeira", lixeira.listar(u));
		return saida;
	}

	/** POST /api/registros/{modulo} : cadastra um registro (ou usuário, para o ADM). */
	@PostMapping("/registros/{modulo}")
	@ResponseStatus(HttpStatus.CREATED)
	public Map<String, Object> criar(@PathVariable String modulo, @RequestBody Map<String, Object> corpo,
			HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		if ("usuarios".equals(modulo)) {
			return serializador.usuario(usuarios.criar(corpo, u));
		}
		return serializador.registro(registros.criar(modulo(modulo), corpo, u), u);
	}

	/** PUT /api/registros/{modulo}/{id} : altera os campos permitidos. */
	@PutMapping("/registros/{modulo}/{id}")
	public Map<String, Object> editar(@PathVariable String modulo, @PathVariable long id,
			@RequestBody Map<String, Object> corpo, HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		if ("usuarios".equals(modulo)) {
			return serializador.usuario(usuarios.editar(id, corpo, u));
		}
		return serializador.registro(registros.editar(modulo(modulo), id, corpo, u), u);
	}

	/** DELETE /api/registros/{modulo}/{id} : lixeira (itens reprovados) ou desligamento de usuário. */
	@DeleteMapping("/registros/{modulo}/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void excluir(@PathVariable String modulo, @PathVariable long id, HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		if ("usuarios".equals(modulo)) {
			usuarios.excluir(id, u);
			return;
		}
		registros.excluir(modulo(modulo), id, u);
	}

	/** POST /api/registros/{modulo}/{id}/enviar-aprovacao : conclui a etapa e abre a solicitação. */
	@PostMapping("/registros/{modulo}/{id}/enviar-aprovacao")
	public Map<String, Object> enviarParaAprovacao(@PathVariable String modulo, @PathVariable long id,
			HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		return serializador.registro(registros.enviarParaAprovacao(modulo(modulo), id, u), u);
	}

	/** POST /api/registros/receitas/{id}/nova-versao : nova versão de receita cujo teste foi reprovado. */
	@PostMapping("/registros/receitas/{id}/nova-versao")
	@ResponseStatus(HttpStatus.CREATED)
	public Map<String, Object> novaVersao(@PathVariable long id, HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		return serializador.registro(registros.novaVersaoDeReceita(id, u), u);
	}

	/** GET /api/registros/receitas/{id}/arquivo/{tipo} : baixa ingredientes ou modo de preparo. */
	@GetMapping("/registros/receitas/{id}/arquivo/{tipo}")
	public ResponseEntity<byte[]> arquivo(@PathVariable long id, @PathVariable String tipo, HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		RegistroService.Arquivo a = registros.arquivoDaReceita(id, tipo, u);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(a.nome(), java.nio.charset.StandardCharsets.UTF_8)
								.build().toString())
				.contentType(MediaType.parseMediaType(a.contentType())).body(a.conteudo());
	}

	/** POST /api/aprovacoes/{id}/decisao : {"status": "Aprovado" | "Reprovado", "rejectionReason": "..."}. */
	@PostMapping("/aprovacoes/{id}/decisao")
	public Map<String, Object> decidir(@PathVariable long id, @RequestBody Map<String, Object> corpo,
			HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		Registro ap = registros.decidir(id, String.valueOf(corpo.getOrDefault("status", "")),
				String.valueOf(corpo.getOrDefault("rejectionReason", "")), u);
		return serializador.registro(ap, u);
	}

	/** POST /api/lixeira/{id}/restaurar */
	@PostMapping("/lixeira/{id}/restaurar")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void restaurar(@PathVariable long id, HttpSession session) {
		lixeira.restaurar(id, auth.exigirLogin(session));
	}

	/** DELETE /api/lixeira : exclui definitivamente os itens da lixeira. */
	@DeleteMapping("/lixeira")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void esvaziar(HttpSession session) {
		lixeira.esvaziar(auth.exigirLogin(session));
	}

	private Modulo modulo(String chave) {
		Modulo m = Modulo.porChave(chave);
		if (m == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Módulo inexistente: " + chave);
		}
		return m;
	}
}
