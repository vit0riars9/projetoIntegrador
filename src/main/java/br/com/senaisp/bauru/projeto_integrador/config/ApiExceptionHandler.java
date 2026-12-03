package br.com.senaisp.bauru.projeto_integrador.config;

import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** Respostas de erro no formato {"message": "..."}, lido pelo front-end. */
@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(ResponseStatusException.class)
	public ResponseEntity<Map<String, String>> status(ResponseStatusException ex) {
		String msg = ex.getReason() == null ? "Não foi possível concluir a operação." : ex.getReason();
		return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", msg));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<Map<String, String>> integridade(DataIntegrityViolationException ex) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(Map.of("message", "Os dados informados conflitam com um registro existente."));
	}
}
