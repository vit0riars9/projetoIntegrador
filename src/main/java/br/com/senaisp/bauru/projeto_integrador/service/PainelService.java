package br.com.senaisp.bauru.projeto_integrador.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.EtapaCiclo;
import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.RegistroRepository;

/**
 * Indicadores (KPIs) do dashboard e exportação de relatórios.
 * Time-to-market = dias entre o cadastro da ideia e a liberação final do produto (Carter, 2012).
 */
@Service
public class PainelService {

	private final RegistroRepository repository;
	private final Serializador serializador;

	public PainelService(RegistroRepository repository, Serializador serializador) {
		this.repository = repository;
		this.serializador = serializador;
	}

	// ================================================================= dashboard

	@Transactional(readOnly = true)
	public Map<String, Object> dashboard() {
		Map<String, Object> d = new LinkedHashMap<>();

		Map<String, Object> projetos = new LinkedHashMap<>();
		projetos.put("total", repository.countByModuloAndExcluidoFalse(Modulo.PROJETOS));
		projetos.put("emAndamento", repository.contarPorStatus(Modulo.PROJETOS, Regras.EM_ANDAMENTO));
		projetos.put("aguardandoAprovacao", repository.contarPorAprovacao(Modulo.PROJETOS, Regras.AGUARDANDO));
		projetos.put("aprovados", repository.contarPorAprovacao(Modulo.PROJETOS, Regras.APROVADO));
		d.put("projetos", projetos);

		Map<String, Object> aprovacoes = new LinkedHashMap<>();
		aprovacoes.put("pendentes", repository.contarPorStatus(Modulo.APROVACOES, Regras.AGUARDANDO));
		aprovacoes.put("aprovadas", repository.contarPorStatus(Modulo.APROVACOES, Regras.APROVADO));
		aprovacoes.put("reprovadas", repository.contarPorStatus(Modulo.APROVACOES, Regras.REPROVADO));
		aprovacoes.put("tempoMedioDias", tempoMedioDeAprovacao());
		d.put("aprovacoes", aprovacoes);

		Map<String, Object> mercado = new LinkedHashMap<>();
		mercado.put("compras", repository.countByModuloAndExcluidoFalse(Modulo.COMPRAS));
		mercado.put("marketing", repository.countByModuloAndExcluidoFalse(Modulo.MARKETING));
		mercado.put("concluidas", repository.contarPorStatus(Modulo.COMPRAS, Regras.CONCLUIDO)
				+ repository.contarPorStatus(Modulo.MARKETING, Regras.CONCLUIDO));
		d.put("analiseMercado", mercado);

		Map<String, Object> testes = new LinkedHashMap<>();
		testes.put("total", repository.countByModuloAndExcluidoFalse(Modulo.TESTES));
		testes.put("aprovados", repository.contarPorStatus(Modulo.TESTES, Regras.APROVADO));
		testes.put("reprovados", repository.contarPorStatus(Modulo.TESTES, Regras.REPROVADO)
				+ repository.contarPorStatus(Modulo.TESTES, Regras.RECUSADO));
		d.put("testes", testes);

		long liberados = repository.contarPorStatus(Modulo.LIBERACOES, Regras.LIBERAR);
		Map<String, Object> lancamento = new LinkedHashMap<>();
		lancamento.put("liberados", liberados);
		lancamento.put("naoLiberados", repository.contarPorStatus(Modulo.LIBERACOES, Regras.NAO_LIBERAR));
		lancamento.put("timeToMarketDias", timeToMarketMedio());
		d.put("lancamento", lancamento);

		d.put("funil", funil(liberados));
		d.put("geradoEm", java.time.LocalDateTime.now().withNano(0).toString());
		return d;
	}

	/** Funil de inovação: quantidade de itens em cada etapa do ciclo de vida. */
	private List<Map<String, Object>> funil(long liberados) {
		long[] porEtapa = new long[EtapaCiclo.values().length];
		for (Modulo m : Modulo.values()) {
			if (m == Modulo.APROVACOES || m == Modulo.LIBERACOES) {
				continue;
			}
			porEtapa[m.getEtapa().ordinal()] += repository.countByModuloAndExcluidoFalse(m);
		}
		porEtapa[EtapaCiclo.APROVACAO.ordinal()] = repository.contarPorStatus(Modulo.APROVACOES, Regras.AGUARDANDO);
		porEtapa[EtapaCiclo.LANCADO.ordinal()] = liberados;
		porEtapa[EtapaCiclo.DESCARTADO.ordinal()] = repository.contarPorStatus(Modulo.LIBERACOES, Regras.NAO_LIBERAR)
				+ repository.contarPorStatus(Modulo.IDEIAS, Regras.RECUSADO);

		List<Map<String, Object>> funil = new ArrayList<>();
		for (EtapaCiclo e : EtapaCiclo.values()) {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("etapa", e.name());
			item.put("rotulo", e.getRotulo());
			item.put("quantidade", porEtapa[e.ordinal()]);
			funil.add(item);
		}
		return funil;
	}

	/** Média, em dias, entre o envio da solicitação e a decisão do gerente. */
	private Double tempoMedioDeAprovacao() {
		long soma = 0;
		int n = 0;
		for (Registro ap : repository.findByModuloAndExcluidoFalseOrderByIdAsc(Modulo.APROVACOES)) {
			String revisao = ap.campo("reviewedAt");
			if (!revisao.isEmpty() && ap.getData() != null) {
				soma += ChronoUnit.DAYS.between(ap.getData(), LocalDate.parse(revisao));
				n++;
			}
		}
		return n == 0 ? null : Math.round(soma * 10.0 / n) / 10.0;
	}

	/** Média, em dias, entre a ideia que originou o produto e a liberação final. */
	private Double timeToMarketMedio() {
		long soma = 0;
		int n = 0;
		for (Registro lib : repository.findByModuloAndExcluidoFalseOrderByIdAsc(Modulo.LIBERACOES)) {
			if (!Regras.LIBERAR.equals(lib.getStatus()) || lib.getData() == null) {
				continue;
			}
			Registro atual = lib;
			for (int saltos = 0; saltos < 10 && atual != null && atual.getModulo() != Modulo.IDEIAS; saltos++) {
				atual = atual.getOrigemId() == null ? null : repository.findById(atual.getOrigemId()).orElse(null);
			}
			if (atual != null && atual.getModulo() == Modulo.IDEIAS && atual.getData() != null) {
				soma += ChronoUnit.DAYS.between(atual.getData(), lib.getData());
				n++;
			}
		}
		return n == 0 ? null : Math.round(soma * 10.0 / n) / 10.0;
	}

	// ================================================================= relatórios (CSV)

	private static final Map<Modulo, String[]> COLUNAS = new LinkedHashMap<>();
	static {
		COLUNAS.put(Modulo.IDEIAS, new String[] { "code:Código", "name:Ideia", "description:Descrição",
				"responsible:Responsável", "department:Departamento", "status:Status", "approvalStatus:Aprovação",
				"date:Data de criação" });
		COLUNAS.put(Modulo.PROJETOS, new String[] { "code:Código", "ideaCode:Ideia", "name:Projeto",
				"description:Descrição", "responsible:Responsável", "status:Status", "approvalStatus:Aprovação",
				"date:Data de criação" });
		COLUNAS.put(Modulo.PRODUTOS, new String[] { "code:Código", "name:Produto", "description:Descrição",
				"projectCode:Projeto", "responsible:Responsável", "status:Status", "approvalStatus:Aprovação",
				"date:Data de criação", "launchDate:Lançamento previsto", "releaseDate:Lançamento real" });
		COLUNAS.put(Modulo.RECEITAS, new String[] { "code:Código", "productCode:Produto", "productName:Nome do produto",
				"version:Versão", "measures:Medidas", "observations:Observações", "rejectionReason:Motivo da reprovação",
				"responsible:Responsável", "status:Status", "date:Data de criação" });
		COLUNAS.put(Modulo.TESTES, new String[] { "code:Código", "recipeCode:Receita", "productName:Produto",
				"version:Versão", "observations:Observações", "rejectionReason:Motivo da reprovação",
				"responsible:Responsável", "status:Status", "approvalStatus:Aprovação", "date:Data" });
		COLUNAS.put(Modulo.COMPRAS, new String[] { "code:Código", "productName:Produto", "suppliers:Fornecedores",
				"materials:Insumos", "costs:Custos", "responsible:Responsável", "status:Status", "date:Data" });
		COLUNAS.put(Modulo.MARKETING, new String[] { "code:Código", "productName:Produto",
				"commercialName:Posicionamento", "targetAudience:Público-alvo", "packaging:Embalagem",
				"responsible:Responsável", "status:Status", "date:Data" });
		COLUNAS.put(Modulo.APROVACOES, new String[] { "requestNo:Solicitação", "stageLabel:Etapa",
				"department:Departamento", "sourceCode:Código do item", "productLabel:Produto / ideia",
				"details:Detalhes", "date:Data", "status:Status", "reviewedBy:Decidido por",
				"reviewedAt:Data da decisão" });
		COLUNAS.put(Modulo.LIBERACOES, new String[] { "code:Código", "productName:Produto",
				"recipeLabel:Receita/versão", "quality:Teste de receita", "purchases:Compras", "marketing:Marketing",
				"releaseDecision:Decisão", "justification:Justificativa", "date:Data" });
	}

	/** Gera o relatório em CSV (UTF-8 com BOM, separador ";" para abrir direto no Excel). */
	@Transactional(readOnly = true)
	public byte[] relatorio(String nome, Usuario quem) {
		StringBuilder csv = new StringBuilder("\uFEFF");
		if ("dashboard".equals(nome)) {
			linha(csv, "Indicador", "Valor");
			achatar(csv, "", dashboard());
		} else {
			Modulo m = Modulo.porChave(nome);
			if (m == null) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Relatório inexistente: " + nome);
			}
			String[] colunas = COLUNAS.get(m);
			String[] titulos = new String[colunas.length];
			for (int i = 0; i < colunas.length; i++) {
				titulos[i] = colunas[i].substring(colunas[i].indexOf(':') + 1);
			}
			linha(csv, titulos);
			if (!Permissoes.podeAcessar(m, quem)) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não tem acesso a este relatório.");
			}
			List<String> aprovaveis = Permissoes.modulosParaAprovar(quem).stream().map(Modulo::getChave).toList();
			for (Registro r : repository.findByModuloAndExcluidoFalseOrderByIdAsc(m)) {
				if (m == Modulo.APROVACOES && !aprovaveis.contains(r.campo("sourceModule"))) {
					continue;
				}
				Map<String, Object> mapa = serializador.registro(r, quem);
				String[] valores = new String[colunas.length];
				for (int i = 0; i < colunas.length; i++) {
					Object v = mapa.get(colunas[i].substring(0, colunas[i].indexOf(':')));
					valores[i] = v == null ? "" : String.valueOf(v);
				}
				linha(csv, valores);
			}
		}
		return csv.toString().getBytes(StandardCharsets.UTF_8);
	}

	@SuppressWarnings("unchecked")
	private void achatar(StringBuilder csv, String prefixo, Map<String, Object> mapa) {
		for (Map.Entry<String, Object> e : mapa.entrySet()) {
			String chave = prefixo.isEmpty() ? e.getKey() : prefixo + " / " + e.getKey();
			if (e.getValue() instanceof Map<?, ?> filho) {
				achatar(csv, chave, (Map<String, Object>) filho);
			} else if (e.getValue() instanceof List<?> lista) {
				for (Object item : lista) {
					Map<String, Object> f = (Map<String, Object>) item;
					linha(csv, chave + " / " + f.get("rotulo"), String.valueOf(f.get("quantidade")));
				}
			} else {
				linha(csv, chave, e.getValue() == null ? "" : String.valueOf(e.getValue()));
			}
		}
	}

	private void linha(StringBuilder csv, String... valores) {
		for (int i = 0; i < valores.length; i++) {
			if (i > 0) {
				csv.append(';');
			}
			csv.append(escapar(valores[i]));
		}
		csv.append("\r\n");
	}

	/** Escapa aspas/separadores e neutraliza fórmulas (=, +, -, @) para evitar CSV injection. */
	private String escapar(String valor) {
		String v = valor == null ? "" : valor;
		if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+([.,]\\d+)?")) {
			v = "'" + v;
		}
		if (v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
			v = "\"" + v.replace("\"", "\"\"") + "\"";
		}
		return v;
	}
}
