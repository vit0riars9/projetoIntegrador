package br.com.senaisp.bauru.projeto_integrador;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import br.com.senaisp.bauru.projeto_integrador.service.SenhaService;

class SenhaServiceTest {

	private final SenhaService senhas = new SenhaService();

	@Test
	void hashConfereComASenhaCorreta() {
		String hash = senhas.gerarHash("senha-segura-123");
		assertTrue(senhas.confere("senha-segura-123", hash));
		assertFalse(senhas.confere("outra-senha", hash));
	}

	@Test
	void mesmaSenhaGeraHashesDiferentes() {
		assertNotEquals(senhas.gerarHash("abc12345"), senhas.gerarHash("abc12345"));
	}
}
