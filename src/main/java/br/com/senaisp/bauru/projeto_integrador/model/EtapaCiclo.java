package br.com.senaisp.bauru.projeto_integrador.model;

/**
 * Etapas do funil de inovação / ciclo de vida de um produto.
 * (Enum de apoio ao model Produto.)
 */
public enum EtapaCiclo {

	IDEIA("Ideia"),
	TESTE_RECEITA("Teste de Receita"),
	ANALISE_MERCADO("Análise de Mercado"),
	APROVACAO("Aprovação"),
	LANCADO("Lançado"),
	DESCARTADO("Descartado");

	private final String rotulo;

	EtapaCiclo(String rotulo) {
		this.rotulo = rotulo;
	}

	public String getRotulo() {
		return rotulo;
	}

	public boolean isFinal() {
		return this == LANCADO || this == DESCARTADO;
	}

	/** Próxima etapa do funil, ou null se a etapa for final. */
	public EtapaCiclo proxima() {
		return switch (this) {
			case IDEIA -> TESTE_RECEITA;
			case TESTE_RECEITA -> ANALISE_MERCADO;
			case ANALISE_MERCADO -> APROVACAO;
			case APROVACAO -> LANCADO;
			default -> null;
		};
	}
}
