package br.com.senaisp.bauru.projeto_integrador.service;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.springframework.stereotype.Component;

/** Hash de senhas com PBKDF2-HMAC-SHA256 (apenas JDK, sem dependências extras). */
@Component
public class SenhaService {

	private static final int ITERACOES = 120_000;
	private static final int TAMANHO_CHAVE = 256;

	public String gerarHash(String senha) {
		byte[] salt = new byte[16];
		new SecureRandom().nextBytes(salt);
		byte[] hash = derivar(senha, salt, ITERACOES);
		return ITERACOES + ":" + Base64.getEncoder().encodeToString(salt) + ":"
				+ Base64.getEncoder().encodeToString(hash);
	}

	public boolean confere(String senha, String armazenado) {
		if (senha == null || armazenado == null) {
			return false;
		}
		String[] partes = armazenado.split(":");
		if (partes.length != 3) {
			return false;
		}
		try {
			int iteracoes = Integer.parseInt(partes[0]);
			byte[] salt = Base64.getDecoder().decode(partes[1]);
			byte[] esperado = Base64.getDecoder().decode(partes[2]);
			return MessageDigest.isEqual(esperado, derivar(senha, salt, iteracoes));
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private byte[] derivar(String senha, byte[] salt, int iteracoes) {
		try {
			PBEKeySpec spec = new PBEKeySpec(senha.toCharArray(), salt, iteracoes, TAMANHO_CHAVE);
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Não foi possível calcular o hash da senha", e);
		}
	}
}
