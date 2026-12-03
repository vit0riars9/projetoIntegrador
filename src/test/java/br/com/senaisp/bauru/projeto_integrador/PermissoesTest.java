package br.com.senaisp.bauru.projeto_integrador;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.service.Permissoes;

class PermissoesTest {

	private static Usuario usuario(String email, String perfil, String departamento) {
		Usuario u = new Usuario();
		u.setEmail(email);
		u.setPerfil(perfil);
		u.setDepartamento(departamento);
		return u;
	}

	private static Registro registro(Modulo m, String criadoPor, String departamento, String aprovacao) {
		Registro r = new Registro();
		r.setModulo(m);
		r.setCriadoPorEmail(criadoPor);
		r.setDepartamento(departamento);
		r.setStatus(Regras.EM_ANDAMENTO);
		r.setAprovacaoStatus(aprovacao);
		return r;
	}

	@Test
	void colaboradorDePedCriaIdeiaMasNaoReceita() {
		Usuario colab = usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED);
		assertTrue(Permissoes.podeCriar(Modulo.IDEIAS, colab));
		assertFalse(Permissoes.podeCriar(Modulo.RECEITAS, colab));
	}

	@Test
	void admNaoAlteraEtapasOperacionaisMasCriaLiberacao() {
		Usuario adm = usuario("adm@x", Usuario.PERFIL_ADM, Regras.DEP_ADMINISTRATIVO);
		assertFalse(Permissoes.podeCriar(Modulo.IDEIAS, adm));
		assertTrue(Permissoes.podeCriar(Modulo.LIBERACOES, adm));
	}

	@Test
	void qualidadeComprasEMarketingSoGerentesCriam() {
		assertTrue(Permissoes.podeCriar(Modulo.TESTES, usuario("q@x", Usuario.PERFIL_GERENTE, Regras.DEP_QUALIDADE)));
		assertFalse(Permissoes.podeCriar(Modulo.COMPRAS, usuario("c@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_COMPRAS)));
	}

	@Test
	void registroAguardandoAprovacaoFicaTravado() {
		Usuario dono = usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED);
		Registro r = registro(Modulo.IDEIAS, "a@x", Regras.DEP_PED, Regras.PENDENTE);
		assertTrue(Permissoes.podeEditar(r, dono));
		r.setAprovacaoStatus(Regras.AGUARDANDO);
		assertFalse(Permissoes.podeEditar(r, dono));
	}

	@Test
	void ideiaRejeitadaNaoPodeSerEditadaNemReenviada() {
		Usuario dono = usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED);
		Registro r = registro(Modulo.IDEIAS, "a@x", Regras.DEP_PED, Regras.REPROVADO);
		r.setStatus(Regras.RECUSADO);
		assertFalse(Permissoes.podeEditar(r, dono));
		assertFalse(Permissoes.podeEnviarParaAprovacao(r, dono));
	}

	@Test
	void ninguemAprovaOQueCriou() {
		Usuario gerente = usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PED);
		Registro origem = registro(Modulo.IDEIAS, "g@x", Regras.DEP_PED, Regras.AGUARDANDO);
		Registro ap = registro(Modulo.APROVACOES, "g@x", Regras.DEP_PED, Regras.NAO_SE_APLICA);
		assertFalse(Permissoes.podeRevisar(ap, origem, gerente));
	}

	@Test
	void gerenteDoMesmoDepartamentoAprovaItemDaEquipe() {
		Usuario gerente = usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PED);
		Registro origem = registro(Modulo.IDEIAS, "a@x", Regras.DEP_PED, Regras.AGUARDANDO);
		Registro ap = registro(Modulo.APROVACOES, "a@x", Regras.DEP_PED, Regras.NAO_SE_APLICA);
		assertTrue(Permissoes.podeRevisar(ap, origem, gerente));
		Usuario outroDepto = usuario("p@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO);
		assertFalse(Permissoes.podeRevisar(ap, origem, outroDepto));
	}

	@Test
	void testeDaQualidadeEAprovadoPeloGerenteDeProducao() {
		Registro origem = registro(Modulo.TESTES, "q@x", Regras.DEP_QUALIDADE, Regras.AGUARDANDO);
		Registro ap = registro(Modulo.APROVACOES, "q@x", Regras.DEP_QUALIDADE, Regras.NAO_SE_APLICA);
		assertTrue(Permissoes.podeRevisar(ap, origem, usuario("p@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO)));
	}

	@Test
	void formulacaoDeReceitaFicaRestritaAosDepartamentosTecnicos() {
		assertTrue(Permissoes.veDadosTecnicosDeReceita(usuario("p@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PRODUCAO)));
		assertFalse(Permissoes.veDadosTecnicosDeReceita(usuario("m@x", Usuario.PERFIL_GERENTE, Regras.DEP_MARKETING)));
	}
}
