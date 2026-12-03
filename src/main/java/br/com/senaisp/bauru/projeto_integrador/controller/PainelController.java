package br.com.senaisp.bauru.projeto_integrador.controller;

import java.util.Map;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.service.AuthService;
import br.com.senaisp.bauru.projeto_integrador.service.PainelService;
import jakarta.servlet.http.HttpSession;

/** Dashboard de KPIs e exportação de relatórios. */
@RestController
@RequestMapping("/api")
public class PainelController {

	private final AuthService auth;
	private final PainelService painel;

	public PainelController(AuthService auth, PainelService painel) {
		this.auth = auth;
		this.painel = painel;
	}

	/** GET /api/dashboard : indicadores calculados no momento da consulta. */
	@GetMapping("/dashboard")
	public Map<String, Object> dashboard(HttpSession session) {
		auth.exigirLogin(session);
		return painel.dashboard();
	}

	/** GET /api/relatorios/{nome} : CSV do módulo (ex.: ideias, receitas) ou "dashboard". */
	@GetMapping("/relatorios/{nome}")
	public ResponseEntity<byte[]> relatorio(@PathVariable String nome, HttpSession session) {
		Usuario u = auth.exigirLogin(session);
		byte[] csv = painel.relatorio(nome, u);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename("plm-" + nome + ".csv").build().toString())
				.contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(csv);
	}
}
