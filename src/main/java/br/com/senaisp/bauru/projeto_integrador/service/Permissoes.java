package br.com.senaisp.bauru.projeto_integrador.service;

import java.util.List;
import java.util.Set;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;

/**
 * Controle de acesso por perfil e departamento. Funções puras (sem banco) para facilitar os testes.
 * Estas regras são aplicadas no servidor; o front-end só as repete para esconder botões.
 */
public final class Permissoes {

	private Permissoes() {
	}

	// ------------------------------------------------------------------ acesso às páginas

	/**
	 * Cada departamento acessa só as próprias etapas. Aprovações: gerentes de P&D e Produção.
	 * Liberação final, usuários e lixeira: somente o ADM geral. O ADM enxerga todo o fluxo.
	 */
	public static boolean podeAcessar(Modulo m, Usuario u) {
		if (u.isAdmin()) {
			return true;
		}
		if (m == Modulo.APROVACOES) {
			return u.isGerente() && Regras.DEPARTAMENTOS_APROVADORES.contains(u.getDepartamento());
		}
		if (m == Modulo.LIBERACOES || m.getDepartamento() == null) {
			return false;
		}
		return m.getDepartamento().equals(u.getDepartamento());
	}

	/** Módulos de origem cujas solicitações o usuário pode analisar na tela de Aprovações. */
	public static List<Modulo> modulosParaAprovar(Usuario u) {
		if (u.isAdmin()) {
			return List.of(Modulo.IDEIAS, Modulo.PROJETOS, Modulo.PRODUTOS, Modulo.TESTES);
		}
		if (!u.isGerente()) {
			return List.of();
		}
		if (Regras.DEP_PED.equals(u.getDepartamento())) {
			return List.of(Modulo.IDEIAS, Modulo.PROJETOS);
		}
		if (Regras.DEP_PRODUCAO.equals(u.getDepartamento())) {
			return List.of(Modulo.PRODUTOS, Modulo.TESTES);
		}
		return List.of();
	}

	/** Dados técnicos das receitas (medidas e arquivos) só para quem tem acesso à etapa. */
	public static boolean veDadosTecnicosDeReceita(Usuario u) {
		return Regras.DEPARTAMENTOS_COM_ACESSO_A_RECEITAS.contains(u.getDepartamento());
	}

	// ------------------------------------------------------------------ criação e edição

	public static boolean podeCriar(Modulo m, Usuario u) {
		if (m == Modulo.LIBERACOES) {
			return u.isAdmin();
		}
		if (u.isAdmin() || !m.isOperacional()) {
			return false;
		}
		if (!m.getDepartamento().equals(u.getDepartamento())) {
			return false;
		}
		if (m == Modulo.TESTES) {
			return !u.isGerente(); // o colaborador de Produção testa; o gerente aprova
		}
		return !m.isEspecialista() || u.isGerente();
	}

	/** Registro aguardando ou já aprovado fica bloqueado para edição. */
	public static boolean travado(Registro r) {
		return Regras.AGUARDANDO.equals(r.getAprovacaoStatus()) || Regras.APROVADO.equals(r.getAprovacaoStatus());
	}

	public static boolean reprovado(Registro r) {
		return Regras.REPROVADO.equals(r.getAprovacaoStatus()) || Regras.REPROVADO.equals(r.getStatus())
				|| Regras.RECUSADO.equals(r.getStatus());
	}

	/** Ideias reprovadas são definitivas: o colaborador deve cadastrar uma nova ideia. */
	public static boolean ideiaRejeitada(Registro r) {
		return r.getModulo() == Modulo.IDEIAS && reprovado(r);
	}

	public static boolean podeEditar(Registro r, Usuario u) {
		if (ideiaRejeitada(r) || u.isAdmin()) {
			return false;
		}
		if (r.getModulo() == Modulo.RECEITAS && (reprovado(r) || Regras.NECESSITA_AJUSTES.equals(r.getStatus()))) {
			return false;
		}
		if (r.getModulo() == Modulo.TESTES && reprovado(r)) {
			return false;
		}
		if (!u.getDepartamento().equals(r.getDepartamento())) {
			return false;
		}
		if (Regras.APROVADO.equals(r.getAprovacaoStatus()) || Regras.APROVADO.equals(r.getStatus())) {
			return false;
		}
		if (r.getModulo().isEspecialista()) {
			return false;
		}
		if (travado(r)) {
			return false;
		}
		return u.getEmail().equalsIgnoreCase(r.getCriadoPorEmail()) || u.isGerente();
	}

	// ------------------------------------------------------------------ aprovações

	/** Quem cria envia: colaboradores enviam os próprios itens; gerentes e ADM não. */
	public static boolean podeEnviarParaAprovacao(Registro r, Usuario u) {
		boolean testeJaReprovado = r.getModulo() == Modulo.TESTES && Regras.RECUSADO.equals(r.getStatus());
		return r.getModulo().isPassaPorAprovacao() && !testeJaReprovado && !ideiaRejeitada(r) && !u.isGerente()
				&& !u.isAdmin() && !travado(r) && u.getDepartamento().equals(r.getDepartamento())
				&& u.getEmail().equalsIgnoreCase(r.getCriadoPorEmail());
	}

	/**
	 * Quem decide uma aprovação: gerente de P&D (ideias e projetos) ou de Produção (produtos e
	 * testes). Ninguém aprova o que criou.
	 */
	public static boolean podeRevisar(Registro aprovacao, Registro origem, Usuario u) {
		if (!u.isGerente() || !Regras.DEPARTAMENTOS_APROVADORES.contains(u.getDepartamento())) {
			return false;
		}
		if (origem.getCriadoPorEmail().equalsIgnoreCase(u.getEmail())) {
			return false;
		}
		String dono = origem.getModulo() == Modulo.TESTES ? Regras.DEP_PRODUCAO : aprovacao.getDepartamento();
		return u.getDepartamento().equals(dono);
	}

	// ------------------------------------------------------------------ exclusão

	private static final Set<Modulo> EXCLUIVEIS = Set.of(Modulo.IDEIAS, Modulo.PROJETOS, Modulo.PRODUTOS,
			Modulo.RECEITAS, Modulo.TESTES);

	/** Somente o ADM geral exclui, e apenas itens reprovados (o restante fica no histórico). */
	public static boolean podeExcluir(Registro r, Usuario u) {
		return u.isAdmin() && EXCLUIVEIS.contains(r.getModulo())
				&& (reprovado(r) || Regras.NECESSITA_AJUSTES.equals(r.getStatus()));
	}

	public static boolean podeExcluirUsuario(Usuario alvo, Usuario u) {
		return u.isAdmin() && !alvo.isAdmin() && !alvo.getEmail().equalsIgnoreCase(u.getEmail());
	}
}
