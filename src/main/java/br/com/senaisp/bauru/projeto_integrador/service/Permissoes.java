package br.com.senaisp.bauru.projeto_integrador.service;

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
		if (r.getModulo().isEspecialista() && r.getModulo() != Modulo.TESTES) {
			return false;
		}
		if (travado(r)) {
			return false;
		}
		return u.getEmail().equalsIgnoreCase(r.getCriadoPorEmail()) || u.isGerente();
	}

	public static boolean podeEnviarParaAprovacao(Registro r, Usuario u) {
		return r.getModulo().isPassaPorAprovacao() && !ideiaRejeitada(r) && !u.isAdmin()
				&& (!u.isGerente() || r.getModulo() == Modulo.TESTES) && !travado(r) && !reprovado(r)
				&& u.getDepartamento().equals(r.getDepartamento())
				&& u.getEmail().equalsIgnoreCase(r.getCriadoPorEmail());
	}

	/**
	 * Quem decide uma aprovação: gerente do mesmo departamento (P&D ou Produção). Os testes da
	 * Qualidade são revisados pelo gerente de Produção, dona da receita. Ninguém aprova o que criou.
	 */
	public static boolean podeRevisar(Registro aprovacao, Registro origem, Usuario u) {
		if (!u.isGerente() || origem.getCriadoPorEmail().equalsIgnoreCase(u.getEmail())) {
			return false;
		}
		boolean mesmoDepartamento = Regras.DEPARTAMENTOS_APROVADORES.contains(u.getDepartamento())
				&& u.getDepartamento().equals(aprovacao.getDepartamento());
		boolean testeRevisadoPelaProducao = origem.getModulo() == Modulo.TESTES
				&& Regras.DEP_PRODUCAO.equals(u.getDepartamento());
		return mesmoDepartamento || testeRevisadoPelaProducao;
	}

	/** Somente o ADM geral exclui, e apenas ideias recusadas (as demais etapas ficam no histórico). */
	public static boolean podeExcluir(Registro r, Usuario u) {
		return u.isAdmin() && r.getModulo() == Modulo.IDEIAS && reprovado(r);
	}

	public static boolean podeExcluirUsuario(Usuario alvo, Usuario u) {
		return u.isAdmin() && !alvo.isAdmin() && !alvo.getEmail().equalsIgnoreCase(u.getEmail());
	}

	public static boolean veDadosTecnicosDeReceita(Usuario u) {
		return Regras.DEPARTAMENTOS_COM_ACESSO_A_RECEITAS.contains(u.getDepartamento());
	}
}
