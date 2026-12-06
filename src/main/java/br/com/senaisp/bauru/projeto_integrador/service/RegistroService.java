package br.com.senaisp.bauru.projeto_integrador.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.RegistroRepository;

/**
 * Regras do fluxo Ideia -> Projeto -> Produto -> Receita (versões) -> Teste de receita ->
 * Análise de Compras -> Análise de Marketing -> Liberação final, com aprovações de gerente.
 * Todas as validações e permissões são feitas aqui, no servidor.
 */
@Service
public class RegistroService {

	private static final int LIMITE_ARQUIVO = 15_000_000; // caracteres do data URL (~11 MB de arquivo)

	private final RegistroRepository repository;

	public RegistroService(RegistroRepository repository) {
		this.repository = repository;
	}

	// ================================================================= consulta

	/**
	 * Registros do módulo que o usuário recebe. Módulos de outros departamentos chegam inteiros
	 * (o Serializador reduz cada item aos campos de referência dos formulários); Aprovações são
	 * filtradas por departamento e Liberação final é exclusiva do ADM.
	 */
	@Transactional(readOnly = true)
	public List<Registro> listarPara(Modulo m, Usuario u) {
		List<Registro> todos = repository.findByModuloAndExcluidoFalseOrderByIdAsc(m);
		if (m == Modulo.APROVACOES) {
			if (!Permissoes.podeAcessar(m, u)) {
				return List.of();
			}
			List<String> permitidos = Permissoes.modulosParaAprovar(u).stream().map(Modulo::getChave).toList();
			return todos.stream().filter(a -> permitidos.contains(a.campo("sourceModule")))
					.filter(a -> u.isAdmin() || ("testes".equals(a.campo("sourceModule")) ? Regras.DEP_PRODUCAO
							: a.getDepartamento()).equals(u.getDepartamento()))
					.toList();
		}
		if (m == Modulo.LIBERACOES && !u.isAdmin()) {
			return List.of();
		}
		return todos;
	}

	@Transactional(readOnly = true)
	public Registro obter(Modulo modulo, long id) {
		return repository.findById(id).filter(r -> r.getModulo() == modulo && !r.isExcluido()).orElseThrow(
				() -> erro(HttpStatus.NOT_FOUND, "Registro não encontrado: " + modulo.getRotulo() + " id " + id));
	}

	/** Conteúdo de um arquivo anexado a uma receita (ingredientes ou modo de preparo). */
	@Transactional(readOnly = true)
	public Arquivo arquivoDaReceita(long id, String tipo, Usuario quem) {
		if (!Permissoes.podeAcessar(Modulo.RECEITAS, quem) || !Permissoes.veDadosTecnicosDeReceita(quem)) {
			throw erro(HttpStatus.FORBIDDEN, "Receitas e dados técnicos são restritos à Produção e ao ADM geral.");
		}
		Registro r = obter(Modulo.RECEITAS, id);
		String prefixo = "ingredientes".equals(tipo) ? "ingredientsFile" : "preparo".equals(tipo) ? "preparationFile" : null;
		if (prefixo == null || r.campo(prefixo + "Data").isEmpty()) {
			throw erro(HttpStatus.NOT_FOUND, "Arquivo não encontrado.");
		}
		String data = r.campo(prefixo + "Data");
		int virgula = data.indexOf(',');
		if (!data.startsWith("data:") || virgula < 0) {
			throw erro(HttpStatus.NOT_FOUND, "Arquivo inválido.");
		}
		String cabecalho = data.substring(5, virgula);
		String contentType = cabecalho.contains(";") ? cabecalho.substring(0, cabecalho.indexOf(';')) : cabecalho;
		byte[] bytes = Base64.getDecoder().decode(data.substring(virgula + 1));
		return new Arquivo(r.campo(prefixo + "Name"), contentType.isEmpty() ? "application/octet-stream" : contentType,
				bytes);
	}

	public record Arquivo(String nome, String contentType, byte[] conteudo) {
	}

	// ================================================================= criação

	@Transactional
	public Registro criar(Modulo m, Map<String, Object> corpo, Usuario u) {
		if (!m.isOperacional() && m != Modulo.LIBERACOES) {
			throw erro(HttpStatus.FORBIDDEN, "Este módulo é gerenciado pelo fluxo do sistema.");
		}
		if (!Permissoes.podeCriar(m, u)) {
			String dep = m == Modulo.LIBERACOES ? "do ADM geral" : "do departamento " + m.getDepartamento();
			throw erro(HttpStatus.FORBIDDEN, "Esta etapa é responsabilidade " + dep + ".");
		}
		if (!prerequisitoAtendido(m)) {
			throw erro(HttpStatus.CONFLICT, mensagemPrerequisito(m));
		}

		Map<String, String> dados = filtrar(m, corpo, false);
		validar(m, dados, true);
		Registro origem = resolverOrigem(m, dados);

		Registro r = new Registro();
		r.setModulo(m);
		r.setCodigo(proximoCodigo(m));
		r.setOrigemId(origem == null ? null : origem.getId());
		r.setData(LocalDate.now());
		r.setCriadoPorEmail(u.getEmail());
		r.setResponsavel(u.getNome());
		r.setPerfil(u.getPerfil());
		r.setDepartamento(m == Modulo.LIBERACOES ? null : m.getDepartamento());
		r.setStatus(Regras.EM_ANDAMENTO);
		r.setAprovacaoStatus(m.isPassaPorAprovacao() ? Regras.PENDENTE : Regras.NAO_SE_APLICA);
		r.getCampos().putAll(dados);

		switch (m) {
		case PROJETOS -> {
			r.getCampos().put("ideaName", origem == null ? "" : origem.campo("name"));
			r.getCampos().put("ideaCode", origem == null ? "" : origem.getCodigo());
		}
		case PRODUTOS -> {
			r.getCampos().put("projectName", origem == null ? "" : origem.campo("name"));
			r.getCampos().put("projectCode", origem == null ? "" : origem.getCodigo());
		}
		case RECEITAS -> {
			if (origem != null && produtoLiberado(origem.getId())) {
				throw erro(HttpStatus.CONFLICT,
						"Produto já liberado para lançamento; não aceita novas versões de receita.");
			}
			r.getCampos().put("productName", origem == null ? "" : origem.campo("name"));
			r.getCampos().put("productCode", origem == null ? "" : origem.getCodigo());
			r.setVersao(proximaVersaoReceita(origem == null ? null : origem.getId()));
		}
		case TESTES -> {
			validarNovoTeste(origem);
			r.getCampos().put("recipeCode", origem.getCodigo());
			r.getCampos().put("recipeName", rotuloReceita(origem));
			r.getCampos().put("productId", origem.campo("productId").isEmpty()
					? (origem.getOrigemId() == null ? "" : String.valueOf(origem.getOrigemId()))
					: origem.campo("productId"));
			r.getCampos().put("productName", origem.campo("productName"));
			r.setVersao(origem.getVersao() == null ? 1 : origem.getVersao());
		}
		case COMPRAS -> {
			herdarProduto(r, origem);
			r.setStatus(Regras.CONCLUIDO);
		}
		case MARKETING -> {
			herdarProduto(r, origem);
			r.setStatus(Regras.CONCLUIDO);
		}
		case LIBERACOES -> {
			herdarProduto(r, origem);
			r.getCampos().put("recipeLabel", rotuloUltimaReceitaAprovada(origem.campo("productId")));
			r.getCampos().put("quality", Regras.APROVADO);
			r.getCampos().put("purchases", Regras.CONCLUIDO);
			r.getCampos().put("marketing", Regras.CONCLUIDO);
			r.setStatus(r.campo("releaseDecision"));
		}
		default -> {
		}
		}

		Registro salvo = repository.save(r);
		if (m == Modulo.LIBERACOES && Regras.LIBERAR.equals(salvo.getStatus())) {
			lancarProduto(salvo.campo("productId"), salvo.getData());
		}
		return salvo;
	}

	// ================================================================= edição

	@Transactional
	public Registro editar(Modulo m, long id, Map<String, Object> corpo, Usuario u) {
		Registro r = obter(m, id);
		if (m == Modulo.LIBERACOES) {
			if (!u.isAdmin()) {
				throw erro(HttpStatus.FORBIDDEN, "Somente o ADM pode alterar a liberação final.");
			}
			if (Regras.LIBERAR.equals(r.getStatus())) {
				throw erro(HttpStatus.CONFLICT, "A decisão de liberação já foi concluída e não pode ser alterada.");
			}
		} else if (!m.isOperacional() || !Permissoes.podeEditar(r, u)) {
			throw erro(HttpStatus.FORBIDDEN, "Você não tem permissão para editar este registro.");
		}

		Map<String, String> dados = filtrar(m, corpo, true);
		Map<String, String> resultante = new HashMap<>(r.getCampos());
		resultante.putAll(dados);
		validar(m, resultante, false);

		r.getCampos().putAll(dados);
		r.setAtualizadoEm(LocalDate.now());

		if (m == Modulo.TESTES) {
			r.setStatus(Regras.EM_ANDAMENTO);
			r.setAprovacaoStatus(Regras.PENDENTE);
		}
		if (m == Modulo.LIBERACOES) {
			r.setStatus(r.campo("releaseDecision"));
			if (Regras.LIBERAR.equals(r.getStatus())) {
				lancarProduto(r.campo("productId"), LocalDate.now());
			}
		}
		return repository.save(r);
	}

	// ================================================================= aprovações

	/** Conclui a etapa e abre uma solicitação de aprovação para o gerente. */
	@Transactional
	public Registro enviarParaAprovacao(Modulo m, long id, Usuario u) {
		if (!m.isPassaPorAprovacao()) {
			throw erro(HttpStatus.CONFLICT, "Esta etapa não passa por aprovação de gerente.");
		}
		Registro r = obter(m, id);
		if (Permissoes.travado(r)) {
			throw erro(HttpStatus.CONFLICT, "Este registro já foi enviado ou aprovado.");
		}
		if (m == Modulo.TESTES) {
			boolean outroTeste = repository.findByModuloAndOrigemIdAndExcluidoFalse(Modulo.TESTES, r.getOrigemId())
					.stream().anyMatch(t -> !t.getId().equals(r.getId()));
			if (Regras.RECUSADO.equals(r.getStatus()) || outroTeste) {
				throw erro(HttpStatus.CONFLICT,
						"Esta versão de receita já foi testada. Após uma reprovação, crie uma nova versão da receita para realizar outro teste.");
			}
		}
		if (!Permissoes.podeEnviarParaAprovacao(r, u)) {
			throw erro(HttpStatus.FORBIDDEN, "Você não pode enviar este registro para aprovação.");
		}

		Registro ap = new Registro();
		ap.setModulo(Modulo.APROVACOES);
		ap.setCodigo(proximoCodigo(Modulo.APROVACOES));
		ap.setOrigemId(r.getId());
		ap.setStatus(Regras.AGUARDANDO);
		ap.setAprovacaoStatus(Regras.NAO_SE_APLICA);
		ap.setDepartamento(m == Modulo.TESTES ? Regras.DEP_PRODUCAO : r.getDepartamento());
		ap.setPerfil(u.getPerfil());
		ap.setResponsavel(r.getResponsavel());
		ap.setCriadoPorEmail(r.getCriadoPorEmail());
		ap.setData(LocalDate.now());

		Map<String, String> c = ap.getCampos();
		c.put("requestNo", String.format("SOL-%04d", repository.findByModulo(Modulo.APROVACOES).size() + 1));
		String item = primeiroPreenchido(r.campo("productName"), r.campo("name"), r.campo("ideaName"),
				r.campo("projectName"));
		c.put("item", item.isEmpty() ? "Item do fluxo" : item);
		c.put("productLabel", c.get("item"));
		c.put("stageLabel", rotuloEtapa(m));
		c.put("sourceCode", r.getCodigo());
		c.put("details", detalhes(m, r));
		c.put("type", m.getChave());
		c.put("sourceModule", m.getChave());
		c.put("sourceId", String.valueOf(r.getId()));
		c.put("requesterEmail", r.getCriadoPorEmail());

		r.setStatus(Regras.CONCLUIDO);
		r.setAprovacaoStatus(Regras.AGUARDANDO);
		if (m == Modulo.TESTES) {
			r.setDepartamento(Regras.DEP_PRODUCAO);
		}
		repository.save(r);
		return repository.save(ap);
	}

	@Transactional
	public Registro decidir(long aprovacaoId, String decisao, String motivo, Usuario u) {
		if (!Regras.APROVADO.equals(decisao) && !Regras.REPROVADO.equals(decisao)) {
			throw erro(HttpStatus.BAD_REQUEST, "Decisão inválida. Use Aprovado ou Reprovado.");
		}
		Registro ap = obter(Modulo.APROVACOES, aprovacaoId);
		if (!Regras.AGUARDANDO.equals(ap.getStatus())) {
			throw erro(HttpStatus.CONFLICT, "Esta solicitação já foi decidida.");
		}
		Registro origem = repository.findById(ap.getOrigemId())
				.orElseThrow(() -> erro(HttpStatus.NOT_FOUND, "O item desta solicitação não existe mais."));
		if (origem.getCriadoPorEmail().equalsIgnoreCase(u.getEmail())) {
			throw erro(HttpStatus.FORBIDDEN,
					"Você não pode aprovar um item criado por você. A solicitação deve ser encaminhada ao ADM geral.");
		}
		if (!Permissoes.podeRevisar(ap, origem, u)) {
			throw erro(HttpStatus.FORBIDDEN, "Você não tem permissão para decidir esta aprovação.");
		}

		boolean aprovado = Regras.APROVADO.equals(decisao);
		String justificativa = motivo == null ? "" : motivo.trim();
		if (!aprovado && justificativa.isEmpty()) {
			justificativa = origem.getModulo() == Modulo.TESTES
					? "Teste reprovado. Consulte o gerente de Produção."
					: "Solicitação reprovada pelo gerente.";
		}
		ap.setStatus(decisao);
		ap.getCampos().put("rejectionReason", aprovado ? "" : justificativa);
		ap.getCampos().put("reviewedBy", u.getEmail());
		ap.getCampos().put("reviewedAt", LocalDate.now().toString());

		origem.setAprovacaoStatus(decisao);
		origem.setStatus(aprovado ? Regras.APROVADO : Regras.RECUSADO);
		origem.getCampos().put("rejectionReason", aprovado ? "" : justificativa);

		if (origem.getModulo() == Modulo.TESTES && origem.getOrigemId() != null) {
			repository.findById(origem.getOrigemId()).filter(rec -> rec.getModulo() == Modulo.RECEITAS)
					.ifPresent(receita -> {
						if (aprovado) {
							receita.setStatus(Regras.APROVADA_NO_TESTE);
							receita.setAprovacaoStatus(Regras.APROVADO);
							receita.getCampos().put("versionLocked", "true");
						} else {
							receita.setStatus(Regras.NECESSITA_AJUSTES);
							receita.setAprovacaoStatus(Regras.NAO_SE_APLICA);
							receita.getCampos().put("rejectionReason", origem.campo("rejectionReason"));
							receita.getCampos().put("feedback", origem.campo("rejectionReason"));
							receita.getCampos().put("lastRejectedTestId", String.valueOf(origem.getId()));
						}
						repository.save(receita);
					});
		}
		repository.save(origem);
		return repository.save(ap);
	}

	// ================================================================= versões

	/**
	 * Nova versão (v+1) de uma receita cujo teste foi reprovado. Só a versão mais recente gera a
	 * próxima, e nunca depois que o produto tem um teste aprovado.
	 */
	@Transactional
	public Registro novaVersaoDeReceita(long id, Usuario u) {
		Registro antiga = obter(Modulo.RECEITAS, id);
		if (u.isAdmin() || !Regras.DEP_PRODUCAO.equals(u.getDepartamento())) {
			throw erro(HttpStatus.FORBIDDEN, "Somente um colaborador de Produção pode criar uma nova versão.");
		}
		List<Registro> testes = repository.findByModuloAndOrigemIdAndExcluidoFalse(Modulo.TESTES, antiga.getId());
		Registro testeReprovado = testes.stream().filter(Permissoes::reprovado).findFirst().orElse(null);
		if (!Regras.NECESSITA_AJUSTES.equals(antiga.getStatus()) && testeReprovado == null) {
			throw erro(HttpStatus.CONFLICT,
					"A nova versão só pode ser criada depois que o teste da receita for reprovado pelo gerente de Produção.");
		}
		if (antiga.getOrigemId() != null && produtoLiberado(antiga.getOrigemId())) {
			throw erro(HttpStatus.CONFLICT, "Produto já liberado para lançamento; não aceita novas versões de receita.");
		}
		List<Registro> familia = repository.findByModuloAndOrigemIdAndExcluidoFalse(Modulo.RECEITAS,
				antiga.getOrigemId());
		if (antiga.getOrigemId() == null) {
			familia = repository.findByModuloAndExcluidoFalseOrderByIdAsc(Modulo.RECEITAS).stream()
					.filter(x -> x.getOrigemId() == null).toList();
		}
		if (familia.stream().anyMatch(x -> "true".equals(x.campo("versionLocked"))) || produtoTemTesteAprovado(antiga)) {
			throw erro(HttpStatus.CONFLICT,
					"Já existe um teste aprovado para este produto. Não é permitido criar novas versões ou testes.");
		}
		int ultima = familia.stream().mapToInt(x -> x.getVersao() == null ? 1 : x.getVersao()).max().orElse(1);
		if ((antiga.getVersao() == null ? 1 : antiga.getVersao()) != ultima) {
			throw erro(HttpStatus.CONFLICT, "Somente a versão mais recente reprovada pode gerar a próxima versão.");
		}
		boolean testeAtivo = testes.stream().anyMatch(t -> !Permissoes.reprovado(t));
		if (testeAtivo) {
			throw erro(HttpStatus.CONFLICT, "Aguarde a decisão do gerente de Produção sobre o teste desta versão.");
		}

		String motivo = primeiroPreenchido(antiga.campo("rejectionReason"), antiga.campo("feedback"),
				testeReprovado == null ? "" : testeReprovado.campo("rejectionReason"));
		Registro nova = new Registro();
		nova.setModulo(Modulo.RECEITAS);
		nova.setCodigo(proximoCodigo(Modulo.RECEITAS));
		nova.setOrigemId(antiga.getOrigemId());
		nova.getCampos().putAll(antiga.getCampos());
		nova.getCampos().put("rejectionReason", motivo);
		nova.getCampos().put("feedback", motivo);
		nova.getCampos().put("lastRejectedTestId",
				testeReprovado != null ? String.valueOf(testeReprovado.getId()) : antiga.campo("lastRejectedTestId"));
		nova.getCampos().put("versionLocked", "false");
		nova.setDepartamento(antiga.getDepartamento());
		nova.setStatus(Regras.EM_ANDAMENTO);
		nova.setAprovacaoStatus(Regras.NAO_SE_APLICA);
		nova.setData(LocalDate.now());
		nova.setCriadoPorEmail(u.getEmail());
		nova.setResponsavel(u.getNome());
		nova.setPerfil(u.getPerfil());
		nova.setVersao(ultima + 1);
		return repository.save(nova);
	}

	// ================================================================= exclusão

	/** Move o item reprovado para a lixeira. Somente o ADM geral. */
	@Transactional
	public void excluir(Modulo m, long id, Usuario u) {
		Registro r = obter(m, id);
		if (!Permissoes.podeExcluir(r, u)) {
			throw erro(HttpStatus.FORBIDDEN, "Somente o administrador pode excluir itens reprovados.");
		}
		r.setExcluido(true);
		r.setExcluidoEm(LocalDate.now());
		r.setExcluidoPor(u.getNome());
		repository.save(r);
	}

	// ================================================================= pré-requisitos

	private boolean prerequisitoAtendido(Modulo m) {
		return switch (m) {
		case PROJETOS -> repository.contarPorAprovacao(Modulo.IDEIAS, Regras.APROVADO) > 0;
		case PRODUTOS -> repository.contarPorAprovacao(Modulo.PROJETOS, Regras.APROVADO) > 0;
		case RECEITAS -> repository.contarPorAprovacao(Modulo.PRODUTOS, Regras.APROVADO) > 0;
		case TESTES -> repository.countByModuloAndExcluidoFalse(Modulo.RECEITAS) > 0;
		case COMPRAS -> repository.contarPorStatus(Modulo.TESTES, Regras.APROVADO) > 0;
		case MARKETING -> repository.contarPorStatus(Modulo.COMPRAS, Regras.CONCLUIDO) > 0;
		case LIBERACOES -> repository.contarPorStatus(Modulo.MARKETING, Regras.CONCLUIDO) > 0
				&& repository.contarPorStatus(Modulo.COMPRAS, Regras.CONCLUIDO) > 0
				&& repository.contarPorStatus(Modulo.TESTES, Regras.APROVADO) > 0;
		default -> true;
		};
	}

	private String mensagemPrerequisito(Modulo m) {
		return switch (m) {
		case PROJETOS -> "É necessário ter uma ideia aprovada.";
		case PRODUTOS -> "É necessário ter um projeto aprovado.";
		case RECEITAS -> "É necessário ter um produto aprovado.";
		case TESTES -> "É necessário ter uma receita cadastrada.";
		case COMPRAS -> "É necessário ter um teste de receita aprovado pelo gerente de Produção.";
		case MARKETING -> "É necessário ter uma análise de Compras concluída.";
		case LIBERACOES -> "Testes, Compras e Marketing precisam estar concluídos antes da liberação final.";
		default -> "A etapa anterior ainda não foi aprovada.";
		};
	}

	/** Valida e carrega o registro da etapa anterior (ex.: a receita de um teste). */
	private Registro resolverOrigem(Modulo m, Map<String, String> dados) {
		String chave = m.getChaveRelacao();
		if (chave == null) {
			return null;
		}
		boolean obrigatorio = Set.of(Modulo.TESTES, Modulo.COMPRAS, Modulo.MARKETING, Modulo.LIBERACOES).contains(m);
		String valor = dados.getOrDefault(chave, "");
		if (valor.isEmpty()) {
			if (obrigatorio) {
				throw erro(HttpStatus.BAD_REQUEST, "Selecione o registro da etapa anterior.");
			}
			return null;
		}
		long idOrigem;
		try {
			idOrigem = Long.parseLong(valor);
		} catch (NumberFormatException e) {
			throw erro(HttpStatus.BAD_REQUEST, "Registro relacionado inválido.");
		}
		Modulo esperado = switch (m) {
		case PROJETOS -> Modulo.IDEIAS;
		case PRODUTOS -> Modulo.PROJETOS;
		case RECEITAS -> Modulo.PRODUTOS;
		case TESTES -> Modulo.RECEITAS;
		case COMPRAS -> Modulo.TESTES;
		case MARKETING -> Modulo.COMPRAS;
		default -> Modulo.MARKETING;
		};
		Registro origem = repository.findById(idOrigem).filter(o -> o.getModulo() == esperado && !o.isExcluido())
				.orElseThrow(() -> erro(HttpStatus.NOT_FOUND, "O registro selecionado não foi encontrado."));
		boolean elegivel = switch (m) {
		case TESTES -> true; // qualquer receita cadastrada pode ser testada (uma vez por versão)
		case COMPRAS -> Regras.APROVADO.equals(origem.getStatus());
		case MARKETING, LIBERACOES -> Regras.CONCLUIDO.equals(origem.getStatus());
		default -> Regras.APROVADO.equals(origem.getAprovacaoStatus());
		};
		if (!elegivel) {
			throw erro(HttpStatus.CONFLICT, "O registro selecionado ainda não está liberado para esta etapa.");
		}
		return origem;
	}

	/** Uma receita recebe um único teste por versão e produto aprovado não é testado de novo. */
	private void validarNovoTeste(Registro receita) {
		if (!repository.findByModuloAndOrigemIdAndExcluidoFalse(Modulo.TESTES, receita.getId()).isEmpty()) {
			throw erro(HttpStatus.CONFLICT,
					"Esta versão de receita já foi testada. Após uma reprovação, crie uma nova versão da receita para realizar outro teste.");
		}
		if (produtoTemTesteAprovado(receita)) {
			throw erro(HttpStatus.CONFLICT, "Já existe um teste aprovado para este produto.");
		}
	}

	/** Há teste aprovado em alguma receita do mesmo produto? */
	private boolean produtoTemTesteAprovado(Registro receita) {
		if (receita.getOrigemId() == null) {
			return false;
		}
		String produtoId = String.valueOf(receita.getOrigemId());
		return repository.findByModuloAndExcluidoFalseOrderByIdAsc(Modulo.TESTES).stream()
				.anyMatch(t -> produtoId.equals(t.campo("productId")) && Regras.APROVADO.equals(t.getStatus())
						&& Regras.APROVADO.equals(t.getAprovacaoStatus()));
	}

	// ================================================================= apoio

	/** Mantém somente os campos permitidos do módulo; na edição, o relacionamento não muda. */
	private Map<String, String> filtrar(Modulo m, Map<String, Object> corpo, boolean edicao) {
		Map<String, String> dados = new LinkedHashMap<>();
		for (String chave : m.getCampos()) {
			if (edicao && chave.equals(m.getChaveRelacao())) {
				continue;
			}
			Object v = corpo == null ? null : corpo.get(chave);
			if (v == null) {
				continue;
			}
			String texto = String.valueOf(v).trim();
			if (edicao && chave.endsWith("FileData") && texto.isEmpty()) {
				continue; // sem novo arquivo: mantém o atual
			}
			dados.put(chave, texto);
		}
		return dados;
	}

	private void validar(Modulo m, Map<String, String> d, boolean criacao) {
		switch (m) {
		case IDEIAS, PROJETOS, PRODUTOS -> {
			if (d.getOrDefault("name", "").length() < 3) {
				throw erro(HttpStatus.BAD_REQUEST, "O nome é obrigatório e deve ter pelo menos 3 caracteres.");
			}
			if (d.getOrDefault("description", "").isEmpty()) {
				throw erro(HttpStatus.BAD_REQUEST, "A descrição é obrigatória.");
			}
			if (m == Modulo.PRODUTOS) {
				try {
					LocalDate.parse(d.getOrDefault("launchDate", ""));
				} catch (DateTimeParseException e) {
					throw erro(HttpStatus.BAD_REQUEST, "Informe a data prevista para lançamento.");
				}
			}
		}
		case RECEITAS -> {
			if (d.getOrDefault("measures", "").isEmpty()) {
				throw erro(HttpStatus.BAD_REQUEST, "A formulação (medidas / quantidades) é obrigatória.");
			}
			if (criacao && (d.getOrDefault("ingredientsFileData", "").isEmpty()
					|| d.getOrDefault("preparationFileData", "").isEmpty())) {
				throw erro(HttpStatus.BAD_REQUEST, "Anexe o arquivo de ingredientes e o do modo de preparo.");
			}
			for (String chave : List.of("ingredientsFileData", "preparationFileData")) {
				String arquivo = d.getOrDefault(chave, "");
				if (!arquivo.isEmpty() && (!arquivo.startsWith("data:") || arquivo.length() > LIMITE_ARQUIVO)) {
					throw erro(HttpStatus.BAD_REQUEST, "Arquivo inválido ou maior que o limite de 10 MB.");
				}
			}
		}
		case TESTES -> {
			if (d.getOrDefault("observations", "").isEmpty()) {
				throw erro(HttpStatus.BAD_REQUEST, "Descreva o teste e o resultado observado.");
			}
		}
		case COMPRAS -> exigir(d, "Preencha fornecedores, insumos e custos.", "suppliers", "materials", "costs");
		case MARKETING -> exigir(d, "Preencha posicionamento, público-alvo e embalagem.", "commercialName",
				"targetAudience", "packaging");
		case LIBERACOES -> {
			if (!List.of(Regras.LIBERAR, Regras.NAO_LIBERAR).contains(d.getOrDefault("releaseDecision", ""))) {
				throw erro(HttpStatus.BAD_REQUEST, "Selecione a decisão final.");
			}
			exigir(d, "Informe a justificativa da decisão.", "justification");
		}
		default -> {
		}
		}
	}

	private void exigir(Map<String, String> d, String mensagem, String... chaves) {
		for (String chave : chaves) {
			if (d.getOrDefault(chave, "").isEmpty()) {
				throw erro(HttpStatus.BAD_REQUEST, mensagem);
			}
		}
	}

	private void herdarProduto(Registro destino, Registro origem) {
		destino.getCampos().put("productId", origem.campo("productId"));
		destino.getCampos().put("productName", origem.campo("productName"));
	}

	private String rotuloReceita(Registro receita) {
		String produto = receita.campo("productName");
		return produto.isEmpty() ? "Receita" : produto + " v" + (receita.getVersao() == null ? 1 : receita.getVersao());
	}

	private String rotuloUltimaReceitaAprovada(String produtoId) {
		Registro melhor = null;
		for (Registro r : repository.findByModuloAndExcluidoFalseOrderByIdAsc(Modulo.RECEITAS)) {
			boolean doProduto = r.getOrigemId() != null && String.valueOf(r.getOrigemId()).equals(produtoId);
			if (doProduto && Regras.APROVADO.equals(r.getAprovacaoStatus())
					&& (melhor == null || r.getVersao() > melhor.getVersao())) {
				melhor = r;
			}
		}
		return melhor == null ? "—" : melhor.getCodigo() + " · v" + melhor.getVersao();
	}

	private int proximaVersaoReceita(Long produtoId) {
		if (produtoId == null) {
			return 1;
		}
		int maior = 0;
		for (Registro r : repository.findByModulo(Modulo.RECEITAS)) {
			if (!r.isExcluido() && produtoId.equals(r.getOrigemId()) && r.getVersao() != null) {
				maior = Math.max(maior, r.getVersao());
			}
		}
		return maior + 1;
	}

	/** Produto com liberação final "Liberar produto" está finalizado. */
	private boolean produtoLiberado(Long produtoId) {
		for (Registro lib : repository.findByModuloAndExcluidoFalseOrderByIdAsc(Modulo.LIBERACOES)) {
			if (Regras.LIBERAR.equals(lib.getStatus()) && Objects.equals(String.valueOf(produtoId), lib.campo("productId"))) {
				return true;
			}
		}
		return false;
	}

	/** Marca o produto como Lançado e registra a data real do lançamento (usada no time-to-market). */
	private void lancarProduto(String produtoId, LocalDate data) {
		if (produtoId == null || produtoId.isEmpty()) {
			return;
		}
		try {
			repository.findById(Long.parseLong(produtoId)).filter(p -> p.getModulo() == Modulo.PRODUTOS)
					.ifPresent(p -> {
						p.setStatus(Regras.LANCADO);
						p.getCampos().put("releaseDate", data.toString());
						repository.save(p);
					});
		} catch (NumberFormatException e) {
			// produto sem vínculo: nada a atualizar
		}
	}

	private String proximoCodigo(Modulo m) {
		int maior = 0;
		for (Registro r : repository.findByModulo(m)) {
			String c = r.getCodigo();
			try {
				maior = Math.max(maior, Integer.parseInt(c.substring(c.lastIndexOf('-') + 1)));
			} catch (RuntimeException e) {
				// código fora do padrão: ignora
			}
		}
		return String.format("%s-%03d", m.getPrefixo(), maior + 1);
	}

	private String rotuloEtapa(Modulo m) {
		return switch (m) {
		case IDEIAS -> "Ideia";
		case PROJETOS -> "Projeto";
		case PRODUTOS -> "Produto";
		case RECEITAS -> "Receita";
		case TESTES -> "Teste de receita";
		case COMPRAS -> "Análise de compras";
		case MARKETING -> "Análise de marketing";
		default -> m.getRotulo();
		};
	}

	private String detalhes(Modulo m, Registro r) {
		return switch (m) {
		case TESTES -> "Resultado do teste: " + ou(r.campo("observations")) + " | Receita: " + ou(r.campo("recipeName"));
		default -> primeiroPreenchido(r.campo("description"), r.campo("observations"));
		};
	}

	private static String ou(String valor) {
		return valor.isEmpty() ? "—" : valor;
	}

	private static String primeiroPreenchido(String... valores) {
		for (String v : valores) {
			if (v != null && !v.isEmpty()) {
				return v;
			}
		}
		return "";
	}

	private static ResponseStatusException erro(HttpStatus status, String mensagem) {
		return new ResponseStatusException(status, mensagem);
	}
}
