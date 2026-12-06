package br.com.senaisp.bauru.projeto_integrador.controller;

import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Verificação de saúde/conexão: GET /api/saude. Público e sem dados sensíveis; serve para conferir
 * se a aplicação alcançou o banco (por exemplo, o Aurora na AWS) e para o health check do load balancer.
 */
@RestController
@RequestMapping("/api")
public class SaudeController {

	private final DataSource dataSource;

	public SaudeController(DataSource dataSource) {
		this.dataSource = dataSource;
	}

	@GetMapping("/saude")
	public ResponseEntity<Map<String, Object>> saude() {
		Map<String, Object> corpo = new LinkedHashMap<>();
		try (Connection c = dataSource.getConnection()) {
			corpo.put("status", "ok");
			corpo.put("banco", c.getMetaData().getDatabaseProductName() + " " + c.getMetaData().getDatabaseProductVersion());
			return ResponseEntity.ok(corpo);
		} catch (Exception e) {
			corpo.put("status", "erro");
			corpo.put("mensagem", "Não foi possível conectar ao banco de dados.");
			return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(corpo);
		}
	}
}
