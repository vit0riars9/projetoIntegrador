package br.com.senaisp.bauru.projeto_integrador.config;

import java.time.LocalDate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.UsuarioRepository;
import br.com.senaisp.bauru.projeto_integrador.service.SenhaService;

/** Cria a conta do ADM geral na primeira execução (se ainda não existir). */
@Component
public class DadosIniciais implements CommandLineRunner {

	private final UsuarioRepository usuarios;
	private final SenhaService senhas;
	private final String adminEmail;
	private final String adminSenha;

	public DadosIniciais(UsuarioRepository usuarios, SenhaService senhas,
			@Value("${plm.admin.email:admin@admin}") String adminEmail,
			@Value("${plm.admin.senha:123admin}") String adminSenha) {
		this.usuarios = usuarios;
		this.senhas = senhas;
		this.adminEmail = adminEmail;
		this.adminSenha = adminSenha;
	}

	@Override
	public void run(String... args) {
		if (usuarios.existsByPerfilAndExcluidoFalse(Usuario.PERFIL_ADM)) {
			return;
		}
		Usuario admin = new Usuario();
		admin.setCodigo("USR-001");
		admin.setUsername("admin");
		admin.setNome("Administrador");
		admin.setTelefone("");
		admin.setEmail(adminEmail.toLowerCase());
		admin.setDepartamento(Regras.DEP_ADMINISTRATIVO);
		admin.setPerfil(Usuario.PERFIL_ADM);
		admin.setSenhaHash(senhas.gerarHash(adminSenha));
		admin.setDataCriacao(LocalDate.now());
		usuarios.save(admin);
	}
}
