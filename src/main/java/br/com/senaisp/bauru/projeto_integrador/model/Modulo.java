package br.com.senaisp.bauru.projeto_integrador.model;

import java.util.Arrays;
import java.util.List;

/**
 * Módulos (etapas) do fluxo de desenvolvimento de produtos que são armazenados na tabela
 * "registros". Cada módulo define: prefixo do código, departamento responsável, se passa por
 * aprovação de gerente, se é exclusivo de gerentes (especialistas) e quais campos aceita.
 */
public enum Modulo {

	IDEIAS("ideias", "IDE", "ideia", "P&D", true, false, true, EtapaCiclo.IDEIA, null,
			"name", "description"),
	PROJETOS("projetos", "PRJ", "projeto", "P&D", true, false, true, EtapaCiclo.IDEIA, "ideaId",
			"name", "description", "ideaId"),
	PRODUTOS("produtos", "PRO", "produto", "Produção", true, false, true, EtapaCiclo.IDEIA, "projectId",
			"name", "description", "projectId", "launchDate"),
	RECEITAS("receitas", "REC", "receita", "Produção", true, false, true, EtapaCiclo.TESTE_RECEITA, "productId",
			"measures", "observations", "productId",
			"ingredientsFileName", "ingredientsFileData", "preparationFileName", "preparationFileData"),
	TESTES("testes", "TES", "teste", "Qualidade", true, true, true, EtapaCiclo.TESTE_RECEITA, "recipeId",
			"recipeId", "observations", "qualityResult"),
	COMPRAS("compras", "COM", "análise de compras", "Compras", false, true, true, EtapaCiclo.ANALISE_MERCADO, "testId",
			"testId", "suppliers", "materials", "costs"),
	MARKETING("marketing", "MKT", "análise de marketing", "Marketing", false, true, true, EtapaCiclo.ANALISE_MERCADO,
			"purchaseId", "purchaseId", "commercialName", "targetAudience", "packaging"),
	APROVACOES("aprovacoes", "APR", "aprovação", null, false, false, false, EtapaCiclo.APROVACAO, null),
	LIBERACOES("liberacoes", "LIB", "liberação final", null, false, false, false, EtapaCiclo.LANCADO, "marketingId",
			"marketingId", "releaseDecision", "justification");

	private final String chave;
	private final String prefixo;
	private final String rotulo;
	private final String departamento;
	private final boolean passaPorAprovacao;
	private final boolean especialista;
	private final boolean operacional;
	private final EtapaCiclo etapa;
	private final String chaveRelacao;
	private final List<String> campos;

	Modulo(String chave, String prefixo, String rotulo, String departamento, boolean passaPorAprovacao,
			boolean especialista, boolean operacional, EtapaCiclo etapa, String chaveRelacao, String... campos) {
		this.chave = chave;
		this.prefixo = prefixo;
		this.rotulo = rotulo;
		this.departamento = departamento;
		this.passaPorAprovacao = passaPorAprovacao;
		this.especialista = especialista;
		this.operacional = operacional;
		this.etapa = etapa;
		this.chaveRelacao = chaveRelacao;
		this.campos = List.of(campos);
	}

	public String getChave() { return chave; }
	public String getPrefixo() { return prefixo; }
	public String getRotulo() { return rotulo; }
	/** Departamento responsável por criar registros deste módulo (null = não se aplica). */
	public String getDepartamento() { return departamento; }
	public boolean isPassaPorAprovacao() { return passaPorAprovacao; }
	/** Etapas de Qualidade, Compras e Marketing: somente gerentes criam. */
	public boolean isEspecialista() { return especialista; }
	public boolean isOperacional() { return operacional; }
	public EtapaCiclo getEtapa() { return etapa; }
	/** Nome do campo que referencia o registro da etapa anterior (null se não houver). */
	public String getChaveRelacao() { return chaveRelacao; }
	/** Campos que o cliente pode enviar para este módulo. */
	public List<String> getCampos() { return campos; }

	public static Modulo porChave(String chave) {
		return Arrays.stream(values()).filter(m -> m.chave.equals(chave)).findFirst().orElse(null);
	}
}
