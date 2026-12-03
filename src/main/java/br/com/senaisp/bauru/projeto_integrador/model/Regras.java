package br.com.senaisp.bauru.projeto_integrador.model;

import java.util.List;
import java.util.Set;

/** Constantes das regras de negócio (status, departamentos e perfis). */
public final class Regras {

	private Regras() {
	}

	public static final String EM_ANDAMENTO = "Em andamento";
	public static final String PENDENTE = "Pendente";
	public static final String AGUARDANDO = "Aguardando aprovação";
	public static final String APROVADO = "Aprovado";
	public static final String REPROVADO = "Reprovado";
	public static final String RECUSADO = "Recusado";
	public static final String CONCLUIDO = "Concluído";
	public static final String NECESSITA_AJUSTES = "Necessita ajustes";
	public static final String LANCADO = "Lançado";
	public static final String LIBERAR = "Liberar produto";
	public static final String NAO_LIBERAR = "Não liberar";
	public static final String NAO_SE_APLICA = "Não se aplica";

	public static final String DEP_ADMINISTRATIVO = "Administrativo";
	public static final String DEP_QUALIDADE = "Qualidade";
	public static final String DEP_PRODUCAO = "Produção";
	public static final String DEP_MARKETING = "Marketing";
	public static final String DEP_COMPRAS = "Compras";
	public static final String DEP_PED = "P&D";

	public static final List<String> DEPARTAMENTOS = List.of(DEP_ADMINISTRATIVO, DEP_QUALIDADE, DEP_PRODUCAO,
			DEP_MARKETING, DEP_COMPRAS, DEP_PED);

	public static final List<String> PERFIS = List.of(Usuario.PERFIL_COLABORADOR, Usuario.PERFIL_GERENTE,
			Usuario.PERFIL_ADM);

	/** Departamentos que aprovam os itens da própria equipe. */
	public static final Set<String> DEPARTAMENTOS_APROVADORES = Set.of(DEP_PED, DEP_PRODUCAO);

	/**
	 * Proteção das receitas: somente estes departamentos enxergam formulação (medidas) e arquivos
	 * de ingredientes/modo de preparo. Os demais veem apenas que existe uma receita.
	 */
	public static final Set<String> DEPARTAMENTOS_COM_ACESSO_A_RECEITAS = Set.of(DEP_PRODUCAO, DEP_PED,
			DEP_QUALIDADE, DEP_ADMINISTRATIVO);

	public static final String ACESSO_RESTRITO = "Acesso restrito";
}
