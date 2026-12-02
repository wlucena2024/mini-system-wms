import { normalizarSlug } from '../auth/rotaUnidade'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import type {
  ArmazemRequest,
  ArmazemResponse,
  TipoArmazem,
  TipoDocumento,
} from '../api/authTypes'
import { useAtualizarArmazem, useCriarArmazem } from '../hooks/useArmazens.ts'
import { useToast } from '../hooks/useToast'
import {
  UFS,
  apenasDigitos,
  documentoValido,
  mascararCep,
  mascararDocumento,
} from '../utils/documento.ts'
import { Button } from './Button'
import { FieldError } from './FieldError'
import { Modal } from './Modal'

interface FormState {
  tipo: TipoArmazem
  tipoDocumento: TipoDocumento
  documento: string
  nome: string
  slug: string
  nomeFantasia: string
  inscricaoEstadual: string
  inscricaoMunicipal: string
  regimeTributario: string
  cnae: string
  cep: string
  logradouro: string
  numero: string
  complemento: string
  bairro: string
  cidade: string
  uf: string
  supervisorNome: string
  supervisorLogin: string
  supervisorSenha: string
}

const REGIMES = ['MEI', 'Simples Nacional', 'Lucro Presumido', 'Lucro Real']

function formularioInicial(armazem: ArmazemResponse | null): FormState {
  if (!armazem) {
    return {
      tipo: 'ARMAZEM',
      tipoDocumento: 'CNPJ',
      documento: '',
      nome: '',
      slug: '',
      nomeFantasia: '',
      inscricaoEstadual: '',
      inscricaoMunicipal: '',
      regimeTributario: '',
      cnae: '',
      cep: '',
      logradouro: '',
      numero: '',
      complemento: '',
      bairro: '',
      cidade: '',
      uf: '',
      supervisorNome: '',
      supervisorLogin: '',
      supervisorSenha: '',
    }
  }
  return {
    tipo: armazem.tipo,
    tipoDocumento: armazem.tipoDocumento,
    documento: mascararDocumento(armazem.tipoDocumento, armazem.documento),
    nome: armazem.nome,
    slug: armazem.slug ?? '',
    nomeFantasia: armazem.nomeFantasia ?? '',
    inscricaoEstadual: armazem.inscricaoEstadual ?? '',
    inscricaoMunicipal: armazem.inscricaoMunicipal ?? '',
    regimeTributario: armazem.regimeTributario ?? '',
    cnae: armazem.cnae ?? '',
    cep: mascararCep(armazem.cep),
    logradouro: armazem.logradouro,
    numero: armazem.numero,
    complemento: armazem.complemento ?? '',
    bairro: armazem.bairro,
    cidade: armazem.cidade,
    uf: armazem.uf,
    supervisorNome: '',
    supervisorLogin: '',
    supervisorSenha: '',
  }
}

/** Opcional vazio vira null. */
function opcional(valor: string): string | null {
  const texto = valor.trim()
  return texto === '' ? null : texto
}

interface ArmazemFormModalProps {
  /** null = cadastro de novo armazem/loja. */
  armazem: ArmazemResponse | null
  onClose: () => void
}

/**
 * Cadastro/edicao de armazem ou loja. O seletor CPF/CNPJ aplica a mascara e muda
 * os rotulos: CNPJ = razao social + inscricao estadual e dados fiscais (opcionais);
 * CPF = nome completo + endereco.
 */
export function ArmazemFormModal({ armazem, onClose }: ArmazemFormModalProps) {
  const { showToast } = useToast()
  const criar = useCriarArmazem()
  const atualizar = useAtualizarArmazem()
  const edicao = armazem !== null

  const [form, setForm] = useState<FormState>(() => formularioInicial(armazem))
  const slugPrevisto = normalizarSlug(form.slug)
  const [erros, setErros] = useState<Record<string, string>>({})

  const pj = form.tipoDocumento === 'CNPJ'
  const salvando = criar.isPending || atualizar.isPending

  function campo<K extends keyof FormState>(chave: K, valor: FormState[K]) {
    setForm((atual) => ({ ...atual, [chave]: valor }))
  }

  function trocarDocumento(tipo: TipoDocumento) {
    if (tipo === form.tipoDocumento) {
      return
    }
    setForm((atual) => ({
      ...atual,
      tipoDocumento: tipo,
      documento: '',
      // Dados fiscais so existem para CNPJ.
      ...(tipo === 'CPF'
        ? {
            nomeFantasia: '',
            inscricaoEstadual: '',
            inscricaoMunicipal: '',
            regimeTributario: '',
            cnae: '',
          }
        : {}),
    }))
    setErros((atuais) => ({ ...atuais, documento: '' }))
  }

  function validar(): Record<string, string> {
    const e: Record<string, string> = {}
    if (!documentoValido(form.tipoDocumento, form.documento)) {
      e.documento = pj ? 'CNPJ inválido.' : 'CPF inválido.'
    }
    if (form.nome.trim() === '') {
      e.nome = pj ? 'Informe a razão social.' : 'Informe o nome completo.'
    }
    if (apenasDigitos(form.cep).length !== 8) {
      e.cep = 'CEP inválido.'
    }
    if (form.logradouro.trim() === '') e.logradouro = 'Informe o logradouro.'
    if (form.numero.trim() === '') e.numero = 'Informe o número.'
    if (form.bairro.trim() === '') e.bairro = 'Informe o bairro.'
    if (form.cidade.trim() === '') e.cidade = 'Informe a cidade.'
    if (form.uf === '') e.uf = 'Selecione a UF.'
    if (!edicao) {
      if (form.supervisorNome.trim() === '') e.supervisorNome = 'Informe o nome do supervisor.'
      if (!/^[a-z0-9._@-]{3,60}$/i.test(form.supervisorLogin.trim())) {
        e.supervisorLogin = 'Use de 3 a 60 caracteres: letras, números, . _ - ou @.'
      }
      if (form.supervisorSenha.length < 8) {
        e.supervisorSenha = 'A senha deve ter ao menos 8 caracteres.'
      }
    }
    return e
  }

  async function handleSubmit(evento: FormEvent) {
    evento.preventDefault()
    const encontrados = validar()
    setErros(encontrados)
    if (Object.keys(encontrados).length > 0) {
      return
    }

    const body: ArmazemRequest = {
      tipo: form.tipo,
      tipoDocumento: form.tipoDocumento,
      documento: apenasDigitos(form.documento),
      nome: form.nome.trim(),
      slug: !armazem && form.slug.trim() ? form.slug.trim() : undefined,
      nomeFantasia: pj ? opcional(form.nomeFantasia) : null,
      inscricaoEstadual: pj ? opcional(form.inscricaoEstadual) : null,
      inscricaoMunicipal: pj ? opcional(form.inscricaoMunicipal) : null,
      regimeTributario: pj ? opcional(form.regimeTributario) : null,
      cnae: pj ? opcional(form.cnae) : null,
      cep: apenasDigitos(form.cep),
      logradouro: form.logradouro.trim(),
      numero: form.numero.trim(),
      complemento: opcional(form.complemento),
      bairro: form.bairro.trim(),
      cidade: form.cidade.trim(),
      uf: form.uf,
      supervisor: edicao
        ? null
        : {
            nome: form.supervisorNome.trim(),
            login: form.supervisorLogin.trim().toLowerCase(),
            senha: form.supervisorSenha,
          },
    }

    try {
      if (armazem) {
        await atualizar.mutateAsync({ id: armazem.id, body })
        showToast('Armazém atualizado.', 'success')
      } else {
        await criar.mutateAsync(body)
        showToast('Armazém cadastrado com o seu supervisor.', 'success')
      }
      onClose()
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.status === 422 && err.violations.length > 0) {
          const mapa: Record<string, string> = {}
          for (const v of err.violations) {
            // Campos do supervisor chegam pelo nome folha (senha/login).
            const chave =
              v.field === 'senha' ? 'supervisorSenha' : v.field === 'login' ? 'supervisorLogin' : v.field
            if (!mapa[chave]) {
              mapa[chave] = v.message
            }
          }
          setErros(mapa)
          return
        }
        showToast(err.message, 'error')
        return
      }
      showToast('Não foi possível salvar o armazém.', 'error')
    }
  }

  return (
    <Modal
      open
      title={edicao ? 'Editar armazém/loja' : 'Novo armazém/loja'}
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={salvando}>
            Cancelar
          </Button>
          <Button type="submit" form="armazem-form" loading={salvando}>
            Salvar
          </Button>
        </>
      }
    >
      <form id="armazem-form" className="form" onSubmit={handleSubmit} noValidate>
        {/* ---------- Identificacao ---------- */}
        <fieldset className="form-section">
          <legend className="form-section__title">Identificação</legend>

          <div className="field">
            <span className="field__label" id="armazem-tipo-label">
              Tipo
            </span>
            <div className="segmented" role="group" aria-labelledby="armazem-tipo-label">
              {(['ARMAZEM', 'LOJA'] as const).map((tipo) => (
                <button
                  key={tipo}
                  type="button"
                  className={
                    form.tipo === tipo ? 'segmented__btn segmented__btn--active' : 'segmented__btn'
                  }
                  aria-pressed={form.tipo === tipo}
                  onClick={() => campo('tipo', tipo)}
                >
                  {tipo === 'ARMAZEM' ? 'Armazém' : 'Loja'}
                </button>
              ))}
            </div>
          </div>

          <div className="field">
            <span className="field__label" id="armazem-doc-label">
              Titular
            </span>
            <div className="segmented" role="group" aria-labelledby="armazem-doc-label">
              <button
                type="button"
                className={!pj ? 'segmented__btn segmented__btn--active' : 'segmented__btn'}
                aria-pressed={!pj}
                onClick={() => trocarDocumento('CPF')}
              >
                Pessoa física (CPF)
              </button>
              <button
                type="button"
                className={pj ? 'segmented__btn segmented__btn--active' : 'segmented__btn'}
                aria-pressed={pj}
                onClick={() => trocarDocumento('CNPJ')}
              >
                Pessoa jurídica (CNPJ)
              </button>
            </div>
          </div>

          <div className="form-grid">
            <div className="field">
              <label className="field__label" htmlFor="armazem-documento">
                {pj ? 'CNPJ *' : 'CPF *'}
              </label>
              <input
                id="armazem-documento"
                className="field__input"
                inputMode="numeric"
                placeholder={pj ? '00.000.000/0000-00' : '000.000.000-00'}
                value={form.documento}
                aria-invalid={Boolean(erros.documento)}
                onChange={(e) => campo('documento', mascararDocumento(form.tipoDocumento, e.target.value))}
              />
              <FieldError message={erros.documento} />
            </div>

            <div className="field field--span">
              <label className="field__label" htmlFor="armazem-nome">
                {pj ? 'Razão social *' : 'Nome completo *'}
              </label>
              <input
                id="armazem-nome"
                className="field__input"
                maxLength={200}
                value={form.nome}
                aria-invalid={Boolean(erros.nome)}
                onChange={(e) => campo('nome', e.target.value)}
              />
              <FieldError message={erros.nome} />
            </div>
            <label className="field field--span">
              <span className="field__label">Slug da unidade</span>
              <input className="field__input" value={form.slug} maxLength={63} readOnly={Boolean(armazem)}
                placeholder="loja-centro" onChange={(e) => campo('slug', e.target.value)} />
              <span className="field__hint">{slugPrevisto
                ? 'Link de acesso: /' + slugPrevisto + '/login'
                : 'Se ficar em branco, o WMS gera o slug pelo nome da unidade.'}</span>
              {!armazem && <span className="field__hint">O slug é permanente depois do cadastro.</span>}
            </label>
          </div>
        </fieldset>

        {/* ---------- Dados fiscais (so CNPJ, opcionais) ---------- */}
        {pj && (
          <fieldset className="form-section">
            <legend className="form-section__title">Dados fiscais (opcionais)</legend>
            <div className="form-grid">
              <div className="field field--span">
                <label className="field__label" htmlFor="armazem-fantasia">
                  Nome fantasia
                </label>
                <input
                  id="armazem-fantasia"
                  className="field__input"
                  maxLength={200}
                  value={form.nomeFantasia}
                  onChange={(e) => campo('nomeFantasia', e.target.value)}
                />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="armazem-ie">
                  Inscrição estadual
                </label>
                <input
                  id="armazem-ie"
                  className="field__input"
                  maxLength={30}
                  value={form.inscricaoEstadual}
                  onChange={(e) => campo('inscricaoEstadual', e.target.value)}
                />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="armazem-im">
                  Inscrição municipal
                </label>
                <input
                  id="armazem-im"
                  className="field__input"
                  maxLength={30}
                  value={form.inscricaoMunicipal}
                  onChange={(e) => campo('inscricaoMunicipal', e.target.value)}
                />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="armazem-regime">
                  Regime tributário
                </label>
                <select
                  id="armazem-regime"
                  className="field__input"
                  value={form.regimeTributario}
                  onChange={(e) => campo('regimeTributario', e.target.value)}
                >
                  <option value="">Não informado</option>
                  {REGIMES.map((regime) => (
                    <option key={regime} value={regime}>
                      {regime}
                    </option>
                  ))}
                </select>
              </div>
              <div className="field">
                <label className="field__label" htmlFor="armazem-cnae">
                  CNAE principal
                </label>
                <input
                  id="armazem-cnae"
                  className="field__input"
                  maxLength={20}
                  value={form.cnae}
                  onChange={(e) => campo('cnae', e.target.value)}
                />
              </div>
            </div>
          </fieldset>
        )}

        {/* ---------- Endereco ---------- */}
        <fieldset className="form-section">
          <legend className="form-section__title">Endereço</legend>
          <div className="form-grid">
            <div className="field">
              <label className="field__label" htmlFor="armazem-cep">
                CEP *
              </label>
              <input
                id="armazem-cep"
                className="field__input"
                inputMode="numeric"
                placeholder="00000-000"
                value={form.cep}
                aria-invalid={Boolean(erros.cep)}
                onChange={(e) => campo('cep', mascararCep(e.target.value))}
              />
              <FieldError message={erros.cep} />
            </div>
            <div className="field field--span">
              <label className="field__label" htmlFor="armazem-logradouro">
                Logradouro *
              </label>
              <input
                id="armazem-logradouro"
                className="field__input"
                maxLength={200}
                value={form.logradouro}
                aria-invalid={Boolean(erros.logradouro)}
                onChange={(e) => campo('logradouro', e.target.value)}
              />
              <FieldError message={erros.logradouro} />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="armazem-numero">
                Número *
              </label>
              <input
                id="armazem-numero"
                className="field__input"
                maxLength={20}
                value={form.numero}
                aria-invalid={Boolean(erros.numero)}
                onChange={(e) => campo('numero', e.target.value)}
              />
              <FieldError message={erros.numero} />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="armazem-complemento">
                Complemento
              </label>
              <input
                id="armazem-complemento"
                className="field__input"
                maxLength={100}
                value={form.complemento}
                onChange={(e) => campo('complemento', e.target.value)}
              />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="armazem-bairro">
                Bairro *
              </label>
              <input
                id="armazem-bairro"
                className="field__input"
                maxLength={100}
                value={form.bairro}
                aria-invalid={Boolean(erros.bairro)}
                onChange={(e) => campo('bairro', e.target.value)}
              />
              <FieldError message={erros.bairro} />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="armazem-cidade">
                Cidade *
              </label>
              <input
                id="armazem-cidade"
                className="field__input"
                maxLength={100}
                value={form.cidade}
                aria-invalid={Boolean(erros.cidade)}
                onChange={(e) => campo('cidade', e.target.value)}
              />
              <FieldError message={erros.cidade} />
            </div>
            <div className="field">
              <label className="field__label" htmlFor="armazem-uf">
                UF *
              </label>
              <select
                id="armazem-uf"
                className="field__input"
                value={form.uf}
                aria-invalid={Boolean(erros.uf)}
                onChange={(e) => campo('uf', e.target.value)}
              >
                <option value="">Selecione</option>
                {UFS.map((uf) => (
                  <option key={uf} value={uf}>
                    {uf}
                  </option>
                ))}
              </select>
              <FieldError message={erros.uf} />
            </div>
          </div>
        </fieldset>

        {/* ---------- Supervisor (so no cadastro) ---------- */}
        {!edicao && (
          <fieldset className="form-section">
            <legend className="form-section__title">Usuário supervisor</legend>
            <p className="field__hint">
              Todo armazém/loja tem um supervisor, que depois cria os demais usuários e define
              as permissões deles.
            </p>
            <div className="form-grid">
              <div className="field field--span">
                <label className="field__label" htmlFor="sup-nome">
                  Nome do supervisor *
                </label>
                <input
                  id="sup-nome"
                  className="field__input"
                  maxLength={150}
                  value={form.supervisorNome}
                  aria-invalid={Boolean(erros.supervisorNome)}
                  onChange={(e) => campo('supervisorNome', e.target.value)}
                />
                <FieldError message={erros.supervisorNome} />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="sup-login">
                  Login *
                </label>
                <input
                  id="sup-login"
                  className="field__input"
                  autoComplete="off"
                  maxLength={60}
                  value={form.supervisorLogin}
                  aria-invalid={Boolean(erros.supervisorLogin)}
                  onChange={(e) => campo('supervisorLogin', e.target.value)}
                />
                <FieldError message={erros.supervisorLogin} />
              </div>
              <div className="field">
                <label className="field__label" htmlFor="sup-senha">
                  Senha inicial *
                </label>
                <input
                  id="sup-senha"
                  className="field__input"
                  type="password"
                  autoComplete="new-password"
                  maxLength={72}
                  value={form.supervisorSenha}
                  aria-invalid={Boolean(erros.supervisorSenha)}
                  onChange={(e) => campo('supervisorSenha', e.target.value)}
                />
                <FieldError message={erros.supervisorSenha} />
              </div>
            </div>
          </fieldset>
        )}
      </form>
    </Modal>
  )
}
