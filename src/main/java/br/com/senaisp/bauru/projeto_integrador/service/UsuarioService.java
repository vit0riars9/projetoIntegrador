package br.com.senaisp.bauru.projeto_integrador.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.UsuarioRepository;

/** Cadastro e administração de contas. Somente o ADM geral gerencia perfis e departamentos. */
@Service
public class UsuarioService {

	private final UsuarioRepository repository;
	private final SenhaService senhas;

	public UsuarioService(UsuarioRepository repository, SenhaService senhas) {
		this.repository = repository;
		this.senhas = senhas;
	}

	/** Cadastro público: sempre entra como Colaborador de P&D ou Produção. */
	@Transactional
	public Usuario registrar(Map<String, Object> corpo) {
		Usuario u = ler(corpo);
		u.setPerfil(Usuario.PERFIL_COLABORADOR);
		if (!List.of(Regras.DEP_PED, Regras.DEP_PRODUCAO).contains(u.getDepartamento())) {
			throw erro(HttpStatus.BAD_REQUEST, "O cadastro público é destinado a colaboradores de P&D ou Produção.");
		}
		return salvarNovo(u, texto(corpo, "password"));
	}

	@Transactional
	public Usuario criar(Map<String, Object> corpo, Usuario admin) {
		exigirAdmin(admin);
		Usuario u = ler(corpo);
		u.setPerfil(texto(corpo, "profile"));
		validarPerfilEDepartamento(u);
		if (Usuario.PERFIL_ADM.equals(u.getPerfil()) && repository.existsByPerfilAndExcluidoFalse(Usuario.PERFIL_ADM)) {
			throw erro(HttpStatus.CONFLICT, "Já existe um ADM geral cadastrado.");
		}
		return salvarNovo(u, texto(corpo, "newPassword"));
	}

	@Transactional
	public Usuario editar(long id, Map<String, Object> corpo, Usuario admin) {
		exigirAdmin(admin);
		Usuario atual = obter(id);
		Usuario novo = ler(corpo);
		novo.setPerfil(texto(corpo, "profile"));
		validarPerfilEDepartamento(novo);
		if (atual.isAdmin() && !Usuario.PERFIL_ADM.equals(novo.getPerfil())) {
			throw erro(HttpStatus.CONFLICT, "O perfil do ADM geral não pode ser alterado.");
		}
		if (Usuario.PERFIL_ADM.equals(novo.getPerfil()) && !atual.isAdmin()
				&& repository.existsByPerfilAndExcluidoFalse(Usuario.PERFIL_ADM)) {
			throw erro(HttpStatus.CONFLICT, "Já existe um ADM geral cadastrado.");
		}
		for (Usuario outro : repository.findByExcluidoFalseOrderByIdAsc()) {
			if (!outro.getId().equals(atual.getId()) && (outro.getEmail().equalsIgnoreCase(novo.getEmail())
					|| outro.getUsername().equalsIgnoreCase(novo.getUsername()))) {
				throw erro(HttpStatus.CONFLICT, "E-mail ou nome de usuário já cadastrado.");
			}
		}
		atual.setUsername(novo.getUsername());
		atual.setNome(novo.getNome());
		atual.setTelefone(novo.getTelefone());
		atual.setEmail(novo.getEmail());
		atual.setDepartamento(novo.getDepartamento());
		atual.setPerfil(novo.getPerfil());
		return repository.save(atual);
	}

	/** Move a conta para a lixeira (soft delete). */
	@Transactional
	public void excluir(long id, Usuario admin) {
		exigirAdmin(admin);
		Usuario alvo = obter(id);
		if (!Permissoes.podeExcluirUsuario(alvo, admin)) {
			throw erro(HttpStatus.FORBIDDEN, "Não é possível excluir o ADM geral nem a própria conta.");
		}
		alvo.setExcluido(true);
		alvo.setExcluidoEm(LocalDate.now());
		alvo.setExcluidoPor(admin.getNome());
		repository.save(alvo);
	}

	public List<Usuario> listar() {
		return repository.findByExcluidoFalseOrderByIdAsc();
	}

	public Usuario obter(long id) {
		return repository.findById(id).filter(u -> !u.isExcluido())
				.orElseThrow(() -> erro(HttpStatus.NOT_FOUND, "Usuário não encontrado: id " + id));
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
		boolean adm = Usuario.PERFIL_ADM.equals(u.getPerfil());
		if (adm) {
			u.setDepartamento(Regras.DEP_ADMINISTRATIVO);
			return;
		}
		if (Regras.DEP_ADMINISTRATIVO.equals(u.getDepartamento())) {
			throw erro(HttpStatus.BAD_REQUEST, "Selecione um departamento válido para este perfil.");
		}
		boolean especialista = List.of(Regras.DEP_QUALIDADE, Regras.DEP_COMPRAS, Regras.DEP_MARKETING)
				.contains(u.getDepartamento());
		if (especialista && !Usuario.PERFIL_GERENTE.equals(u.getPerfil())) {
			throw erro(HttpStatus.BAD_REQUEST, "Qualidade, Compras e Marketing possuem somente o perfil Gerente.");
		}
		if (Usuario.PERFIL_COLABORADOR.equals(u.getPerfil())
				&& !List.of(Regras.DEP_PED, Regras.DEP_PRODUCAO).contains(u.getDepartamento())) {
			throw erro(HttpStatus.BAD_REQUEST, "Colaboradores atuam somente em P&D ou Produção.");
		}
	}

	private Usuario salvarNovo(Usuario u, String senha) {
		if (senha.length() < 8) {
			throw erro(HttpStatus.BAD_REQUEST, "A senha precisa ter pelo menos 8 caracteres.");
		}
		if (repository.existsByEmailIgnoreCaseAndExcluidoFalseOrUsernameIgnoreCaseAndExcluidoFalse(u.getEmail(),
				u.getUsername())) {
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
