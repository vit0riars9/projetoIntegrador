package br.com.senaisp.bauru.projeto_integrador.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.RegistroRepository;
import br.com.senaisp.bauru.projeto_integrador.repository.UsuarioRepository;

/** Cadastro e administração de contas. Somente o ADM geral gerencia perfis e departamentos. */
@Service
public class UsuarioService {

	private final UsuarioRepository repository;
	private final RegistroRepository registros;
	private final SenhaService senhas;
	private final boolean cadastroPublicoPermiteGerente;
	private final boolean redefinicaoSemVerificacao;

	public UsuarioService(UsuarioRepository repository, RegistroRepository registros, SenhaService senhas,
			@Value("${plm.cadastro.permite-gerente:true}") boolean cadastroPublicoPermiteGerente,
			@Value("${plm.senha.redefinicao-sem-verificacao:false}") boolean redefinicaoSemVerificacao) {
		this.repository = repository;
		this.registros = registros;
		this.senhas = senhas;
		this.cadastroPublicoPermiteGerente = cadastroPublicoPermiteGerente;
		this.redefinicaoSemVerificacao = redefinicaoSemVerificacao;
	}

	/** Cadastro público (tela de login): P&D, Produção, Compras ou Marketing; Gerente ou Colaborador. */
	@Transactional
	public Usuario registrar(Map<String, Object> corpo) {
		Usuario u = ler(corpo);
		u.setPerfil(texto(corpo, "profile"));
		if (!List.of(Regras.DEP_PED, Regras.DEP_PRODUCAO, Regras.DEP_COMPRAS, Regras.DEP_MARKETING)
				.contains(u.getDepartamento())) {
			throw erro(HttpStatus.BAD_REQUEST, "Selecione um departamento válido.");
		}
		if (!List.of(Usuario.PERFIL_GERENTE, Usuario.PERFIL_COLABORADOR).contains(u.getPerfil())) {
			throw erro(HttpStatus.BAD_REQUEST, "Selecione o perfil.");
		}
		if (u.isGerente() && !cadastroPublicoPermiteGerente) {
			throw erro(HttpStatus.FORBIDDEN, "Contas de Gerente são criadas pelo ADM geral.");
		}
		validarPerfilEDepartamento(u);
		return salvarNovo(u, texto(corpo, "password"));
	}

	@Transactional
	public Usuario criar(Map<String, Object> corpo, Usuario admin) {
		exigirAdmin(admin);
		Usuario u = ler(corpo);
		u.setPerfil(texto(corpo, "profile"));
		validarPerfilEDepartamento(u);
		if (Usuario.PERFIL_ADM.equals(u.getPerfil()) && repository.existsByPerfil(Usuario.PERFIL_ADM)) {
			throw erro(HttpStatus.CONFLICT, "Já existe um ADM geral cadastrado.");
		}
		return salvarNovo(u, texto(corpo, "newPassword"));
	}

	/** O ADM altera somente departamento e perfil; o e-mail serve apenas para confirmar a conta. */
	@Transactional
	public Usuario editar(long id, Map<String, Object> corpo, Usuario admin) {
		exigirAdmin(admin);
		Usuario atual = obter(id);
		String email = texto(corpo, "email").toLowerCase();
		if (!atual.getEmail().equalsIgnoreCase(email)) {
			throw erro(HttpStatus.BAD_REQUEST, "O e-mail é apenas para identificação e não pode ser alterado nesta tela.");
		}
		Usuario novo = new Usuario();
		novo.setDepartamento(texto(corpo, "department"));
		novo.setPerfil(texto(corpo, "profile"));
		validarPerfilEDepartamento(novo);
		if (atual.isAdmin() && !novo.isAdmin()) {
			throw erro(HttpStatus.CONFLICT, "O perfil do ADM geral não pode ser alterado.");
		}
		if (novo.isAdmin() && !atual.isAdmin() && repository.existsByPerfil(Usuario.PERFIL_ADM)) {
			throw erro(HttpStatus.CONFLICT, "Já existe um ADM geral cadastrado.");
		}
		atual.setDepartamento(novo.getDepartamento());
		atual.setPerfil(novo.getPerfil());
		return repository.save(atual);
	}

	/** Desligamento: a conta é removida e perde o acesso. O histórico dos registros é mantido. */
	@Transactional
	public void excluir(long id, Usuario admin) {
		exigirAdmin(admin);
		Usuario alvo = obter(id);
		if (!Permissoes.podeExcluirUsuario(alvo, admin)) {
			throw erro(HttpStatus.FORBIDDEN, "Não é possível excluir o ADM geral nem a própria conta.");
		}
		repository.delete(alvo);
	}

	/** Meu perfil: nome de usuário, nome, telefone, e-mail e (opcional) nova senha. */
	@Transactional
	public Usuario atualizarPerfil(Usuario logado, Map<String, Object> corpo) {
		Usuario u = obter(logado.getId());
		String username = texto(corpo, "username");
		String nome = texto(corpo, "name");
		String email = texto(corpo, "email").toLowerCase();
		String senha = texto(corpo, "password");
		if (username.isEmpty() || nome.isEmpty() || !email.contains("@")) {
			throw erro(HttpStatus.BAD_REQUEST, "Preencha nome de usuário, nome completo e e-mail.");
		}
		if (!senha.isEmpty() && senha.length() < 8) {
			throw erro(HttpStatus.BAD_REQUEST, "A nova senha precisa ter pelo menos 8 caracteres.");
		}
		for (Usuario outro : repository.findAllByOrderByIdAsc()) {
			if (!outro.getId().equals(u.getId())
					&& (outro.getEmail().equalsIgnoreCase(email) || outro.getUsername().equalsIgnoreCase(username))) {
				throw erro(HttpStatus.CONFLICT, "Este e-mail ou nome de usuário já está em uso por outra conta.");
			}
		}
		String emailAntigo = u.getEmail();
		u.setUsername(username);
		u.setNome(nome);
		u.setTelefone(texto(corpo, "phone"));
		u.setEmail(email);
		if (!senha.isEmpty()) {
			u.setSenhaHash(senhas.gerarHash(senha));
		}
		Usuario salvo = repository.save(u);
		if (!emailAntigo.equalsIgnoreCase(email)) {
			registros.trocarEmailDoCriador(emailAntigo, email);
		}
		return salvo;
	}

	/**
	 * "Esqueci minha senha". Sem envio de e-mail não há como confirmar quem pede, então esta rota
	 * fica DESLIGADA por padrão (plm.senha.redefinicao-sem-verificacao=false) e nunca atua no ADM geral.
	 */
	@Transactional
	public void redefinirSenha(Map<String, Object> corpo) {
		if (!redefinicaoSemVerificacao) {
			throw erro(HttpStatus.FORBIDDEN,
					"A redefinição de senha por esta tela está desativada. Solicite a troca ao ADM geral.");
		}
		String senha = texto(corpo, "password");
		if (senha.length() < 8) {
			throw erro(HttpStatus.BAD_REQUEST, "A senha precisa ter pelo menos 8 caracteres.");
		}
		Usuario u = repository.findByEmailIgnoreCase(texto(corpo, "email"))
				.orElseThrow(() -> erro(HttpStatus.NOT_FOUND, "Não encontramos uma conta com esse e-mail."));
		if (u.isAdmin()) {
			throw erro(HttpStatus.FORBIDDEN, "A senha do ADM geral não pode ser redefinida por esta tela.");
		}
		u.setSenhaHash(senhas.gerarHash(senha));
		repository.save(u);
	}

	public List<Usuario> listar() {
		return repository.findAllByOrderByIdAsc();
	}

	public Usuario obter(long id) {
		return repository.findById(id).orElseThrow(() -> erro(HttpStatus.NOT_FOUND, "Usuário não encontrado: id " + id));
	}

	// ------------------------------------------------------------------ apoio

	private Usuario ler(Map<String, Object> corpo) {
		Usuario u = new Usuario();
		u.setUsername(texto(corpo, "username"));
		u.setNome(texto(corpo, "name"));
		u.setTelefone(texto(corpo, "phone"));
		u.setEmail(texto(corpo, "email").toLowerCase());
		u.setDepartamento(texto(corpo, "department"));
		if (u.getUsername().isEmpty() || u.getNome().isEmpty() || u.getEmail().isEmpty()
				|| !u.getEmail().contains("@")) {
			throw erro(HttpStatus.BAD_REQUEST, "Informe nome de usuário, nome completo e um e-mail válido.");
		}
		return u;
	}

	private void validarPerfilEDepartamento(Usuario u) {
		if (!Regras.PERFIS.contains(u.getPerfil()) || !Regras.DEPARTAMENTOS.contains(u.getDepartamento())) {
			throw erro(HttpStatus.BAD_REQUEST, "Selecione um perfil e um departamento válidos.");
		}
		if (Usuario.PERFIL_ADM.equals(u.getPerfil())) {
			u.setDepartamento(Regras.DEP_ADMINISTRATIVO);
			return;
		}
		if (Regras.DEP_ADMINISTRATIVO.equals(u.getDepartamento())) {
			throw erro(HttpStatus.BAD_REQUEST, "Selecione um departamento válido para este perfil.");
		}
		boolean apoio = List.of(Regras.DEP_COMPRAS, Regras.DEP_MARKETING).contains(u.getDepartamento());
		if (apoio && !Usuario.PERFIL_GERENTE.equals(u.getPerfil())) {
			throw erro(HttpStatus.BAD_REQUEST, "Compras e Marketing possuem somente o perfil Gerente.");
		}
	}

	private Usuario salvarNovo(Usuario u, String senha) {
		if (senha.length() < 8) {
			throw erro(HttpStatus.BAD_REQUEST, "A senha precisa ter pelo menos 8 caracteres.");
		}
		if (repository.existsByEmailIgnoreCaseOrUsernameIgnoreCase(u.getEmail(), u.getUsername())) {
			throw erro(HttpStatus.CONFLICT, "Este e-mail ou nome de usuário já está cadastrado.");
		}
		u.setSenhaHash(senhas.gerarHash(senha));
		u.setDataCriacao(LocalDate.now());
		u.setCodigo(proximoCodigo());
		return repository.save(u);
	}

	private String proximoCodigo() {
		int maior = 0;
		for (Usuario u : repository.findAll()) {
			String c = u.getCodigo();
			try {
				maior = Math.max(maior, Integer.parseInt(c.substring(c.lastIndexOf('-') + 1)));
			} catch (RuntimeException e) {
				// código fora do padrão: ignora
			}
		}
		return String.format("USR-%03d", maior + 1);
	}

	private void exigirAdmin(Usuario u) {
		if (!u.isAdmin()) {
			throw erro(HttpStatus.FORBIDDEN, "Somente o ADM geral pode gerenciar usuários.");
		}
	}

	static String texto(Map<String, Object> corpo, String chave) {
		Object v = corpo == null ? null : corpo.get(chave);
		return v == null ? "" : String.valueOf(v).trim();
	}

	static ResponseStatusException erro(HttpStatus status, String mensagem) {
		return new ResponseStatusException(status, mensagem);
	}
}
