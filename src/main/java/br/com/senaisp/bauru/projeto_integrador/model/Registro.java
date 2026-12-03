package br.com.senaisp.bauru.projeto_integrador.model;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

/**
 * Registro de uma etapa do fluxo (ideia, projeto, produto, receita/versão, teste, análise de
 * compras, análise de marketing, aprovação ou liberação final).
 *
 * As colunas comuns ficam na própria tabela; os campos específicos de cada módulo ficam na tabela
 * "registro_campos" (chave/valor), o que permite versionar e evoluir os formulários sem alterar o
 * esquema.
 */
@Entity
@Table(name = "registros", indexes = {
		@Index(name = "idx_registro_modulo", columnList = "modulo"),
		@Index(name = "idx_registro_origem", columnList = "origem_id") })
public class Registro {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Modulo modulo;

	@Column(nullable = false, length = 20)
	private String codigo;

	/** Registro da etapa anterior (ideia -> projeto -> produto -> receita -> teste -> ...). */
	@Column(name = "origem_id")
	private Long origemId;

	@Column(length = 40)
	private String status;

	@Column(name = "aprovacao_status", length = 40)
	private String aprovacaoStatus;

	@Column(length = 40)
	private String departamento;

	@Column(length = 40)
	private String perfil;

	@Column(length = 120)
	private String responsavel;

	@Column(name = "criado_por_email", length = 160)
	private String criadoPorEmail;

	/** Número da versão (receitas e testes). */
	private Integer versao;

	@Column(name = "data_criacao")
	private LocalDate data;

	@Column(name = "atualizado_em")
	private LocalDate atualizadoEm;

	private boolean excluido;

	@Column(name = "excluido_em")
	private LocalDate excluidoEm;

	@Column(name = "excluido_por", length = 120)
	private String excluidoPor;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "registro_campos", joinColumns = @JoinColumn(name = "registro_id"))
	@MapKeyColumn(name = "chave", length = 60)
	@Lob
	@Column(name = "valor")
	private Map<String, String> campos = new HashMap<>();

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }

	public Modulo getModulo() { return modulo; }
	public void setModulo(Modulo modulo) { this.modulo = modulo; }

	public String getCodigo() { return codigo; }
	public void setCodigo(String codigo) { this.codigo = codigo; }

	public Long getOrigemId() { return origemId; }
	public void setOrigemId(Long origemId) { this.origemId = origemId; }

	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }

	public String getAprovacaoStatus() { return aprovacaoStatus; }
	public void setAprovacaoStatus(String aprovacaoStatus) { this.aprovacaoStatus = aprovacaoStatus; }

	public String getDepartamento() { return departamento; }
	public void setDepartamento(String departamento) { this.departamento = departamento; }

	public String getPerfil() { return perfil; }
	public void setPerfil(String perfil) { this.perfil = perfil; }

	public String getResponsavel() { return responsavel; }
	public void setResponsavel(String responsavel) { this.responsavel = responsavel; }

	public String getCriadoPorEmail() { return criadoPorEmail; }
	public void setCriadoPorEmail(String criadoPorEmail) { this.criadoPorEmail = criadoPorEmail; }

	public Integer getVersao() { return versao; }
	public void setVersao(Integer versao) { this.versao = versao; }

	public LocalDate getData() { return data; }
	public void setData(LocalDate data) { this.data = data; }

	public LocalDate getAtualizadoEm() { return atualizadoEm; }
	public void setAtualizadoEm(LocalDate atualizadoEm) { this.atualizadoEm = atualizadoEm; }

	public boolean isExcluido() { return excluido; }
	public void setExcluido(boolean excluido) { this.excluido = excluido; }

	public LocalDate getExcluidoEm() { return excluidoEm; }
	public void setExcluidoEm(LocalDate excluidoEm) { this.excluidoEm = excluidoEm; }

	public String getExcluidoPor() { return excluidoPor; }
	public void setExcluidoPor(String excluidoPor) { this.excluidoPor = excluidoPor; }

	public Map<String, String> getCampos() { return campos; }
	public void setCampos(Map<String, String> campos) { this.campos = campos; }

	/** Atalho para ler um campo específico do módulo (nunca retorna null). */
	public String campo(String chave) {
		String v = campos.get(chave);
		return v == null ? "" : v;
	}
}
