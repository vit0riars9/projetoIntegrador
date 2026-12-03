package br.com.senaisp.bauru.projeto_integrador.model;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** Conta de usuário do sistema (a senha é guardada apenas como hash PBKDF2). */
@Entity
@Table(name = "usuarios", uniqueConstraints = {
		@UniqueConstraint(name = "uk_usuario_email", columnNames = "email"),
		@UniqueConstraint(name = "uk_usuario_username", columnNames = "username") })
public class Usuario {

	public static final String PERFIL_COLABORADOR = "Colaborador";
	public static final String PERFIL_GERENTE = "Gerente";
	public static final String PERFIL_ADM = "ADM geral";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 20)
	private String codigo;

	@Column(nullable = false, length = 60)
	private String username;

	@Column(nullable = false, length = 120)
	private String nome;

	@Column(length = 30)
	private String telefone;

	@Column(nullable = false, length = 160)
	private String email;

	@Column(nullable = false, length = 40)
	private String departamento;

	@Column(nullable = false, length = 40)
	private String perfil;

	@Column(name = "senha_hash", nullable = false, length = 200)
	private String senhaHash;

	@Column(name = "data_criacao")
	private LocalDate dataCriacao;

	private boolean excluido;

	@Column(name = "excluido_em")
	private LocalDate excluidoEm;

	@Column(name = "excluido_por", length = 120)
	private String excluidoPor;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }

	public String getCodigo() { return codigo; }
	public void setCodigo(String codigo) { this.codigo = codigo; }

	public String getUsername() { return username; }
	public void setUsername(String username) { this.username = username; }

	public String getNome() { return nome; }
	public void setNome(String nome) { this.nome = nome; }

	public String getTelefone() { return telefone; }
	public void setTelefone(String telefone) { this.telefone = telefone; }

	public String getEmail() { return email; }
	public void setEmail(String email) { this.email = email; }

	public String getDepartamento() { return departamento; }
	public void setDepartamento(String departamento) { this.departamento = departamento; }

	public String getPerfil() { return perfil; }
	public void setPerfil(String perfil) { this.perfil = perfil; }

	public String getSenhaHash() { return senhaHash; }
	public void setSenhaHash(String senhaHash) { this.senhaHash = senhaHash; }

	public LocalDate getDataCriacao() { return dataCriacao; }
	public void setDataCriacao(LocalDate dataCriacao) { this.dataCriacao = dataCriacao; }

	public boolean isExcluido() { return excluido; }
	public void setExcluido(boolean excluido) { this.excluido = excluido; }

	public LocalDate getExcluidoEm() { return excluidoEm; }
	public void setExcluidoEm(LocalDate excluidoEm) { this.excluidoEm = excluidoEm; }

	public String getExcluidoPor() { return excluidoPor; }
	public void setExcluidoPor(String excluidoPor) { this.excluidoPor = excluidoPor; }

	public boolean isAdmin() { return PERFIL_ADM.equals(perfil); }
	public boolean isGerente() { return PERFIL_GERENTE.equals(perfil); }
}
