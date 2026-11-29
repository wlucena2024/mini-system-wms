import { ShieldCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { prepararMfa, verificarMfa } from '../api/auth'
import type { LoginResponse } from '../api/authTypes'
import { ApiError } from '../api/client'
import { Button } from './Button'

interface MasterMfaFormProps {
  desafio: LoginResponse
  onCancel: () => void
  onSuccess: (sessao: LoginResponse) => void
}

export function MasterMfaForm({ desafio, onCancel, onSuccess }: MasterMfaFormProps) {
  const [config, setConfig] = useState<{ chaveManual: string | null } | null>(null)
  const [confirmacao, setConfirmacao] = useState<Awaited<ReturnType<typeof verificarMfa>> | null>(null)
  const [codigo, setCodigo] = useState('')
  const [recuperacao, setRecuperacao] = useState(false)
  const [erro, setErro] = useState('')
  const [enviando, setEnviando] = useState(false)

  useEffect(() => {
    let cancelado = false
    prepararMfa(desafio.token).then((valor) => {
      if (!cancelado) setConfig(valor)
    }).catch((e) => {
      if (!cancelado) setErro(e instanceof ApiError ? e.message : 'Não foi possível iniciar a verificação.')
    })
    return () => { cancelado = true }
  }, [desafio.token])

  async function verificar(evento: FormEvent) {
    evento.preventDefault()
    setErro('')
    setEnviando(true)
    try {
      const resposta = await verificarMfa(desafio.token, codigo)
      if (resposta.codigosRecuperacao.length) setConfirmacao(resposta)
      else onSuccess(resposta.sessao)
    } catch (e) {
      setErro(e instanceof ApiError ? e.message : 'Não foi possível verificar o código.')
    } finally {
      setEnviando(false)
    }
  }

  return (
    <main className="auth-page auth-page--admin">
      <section className="auth-card" aria-labelledby="mfa-titulo">
        <span className="brand-mark auth-card__logo" aria-hidden="true"><ShieldCheck size={25} /></span>
        <h1 className="auth-card__title" id="mfa-titulo">{confirmacao ? 'Códigos de recuperação' : 'Autenticação em dois fatores'}</h1>
        {erro && <p className="auth-alert auth-alert--danger" role="alert">{erro}</p>}
        {confirmacao ? (
          <>
            <p className="auth-card__subtitle">Guarde estes códigos em um local seguro. Cada um pode ser usado uma vez se você perder acesso ao autenticador.</p>
            <ul className="admin-recovery-codes">{confirmacao.codigosRecuperacao.map((item) => <li key={item}><code>{item}</code></li>)}</ul>
            <Button onClick={() => onSuccess(confirmacao.sessao)}>Guardei os códigos</Button>
          </>
        ) : (
          <>
            {!config && !erro && <p className="auth-card__subtitle" role="status">Preparando a verificação…</p>}
            {config && (
              <form className="form" onSubmit={verificar}>
                {config.chaveManual && (
                  <div className="field">
                    <p>No aplicativo autenticador, adicione uma conta <strong>PonteWMS</strong> com a chave abaixo e selecione código baseado em tempo.</p>
                    <label className="field__label" htmlFor="mfa-chave">Chave de configuração</label>
                    <input className="field__input admin-totp-key" id="mfa-chave" value={config.chaveManual} readOnly spellCheck={false} onFocus={(e) => e.target.select()} />
                  </div>
                )}
                <div className="field">
                  <label className="field__label" htmlFor="mfa-codigo">{recuperacao ? 'Código de recuperação' : 'Código de seis dígitos do aplicativo'}</label>
                  <input className="field__input" id="mfa-codigo" required autoFocus
                    maxLength={recuperacao ? 19 : 6} pattern={recuperacao ? undefined : '[0-9]{6}'}
                    inputMode={recuperacao ? 'text' : 'numeric'} autoComplete={recuperacao ? 'off' : 'one-time-code'}
                    value={codigo} onChange={(e) => setCodigo(e.target.value)} />
                </div>
                <Button type="submit" loading={enviando}>{config.chaveManual ? 'Ativar segundo fator' : 'Verificar e entrar'}</Button>
                {!config.chaveManual && (
                  <Button variant="ghost" disabled={enviando} onClick={() => { setCodigo(''); setErro(''); setRecuperacao(!recuperacao) }}>
                    {recuperacao ? 'Usar o aplicativo autenticador' : 'Usar um código de recuperação'}
                  </Button>
                )}
              </form>
            )}
            <Button variant="ghost" disabled={enviando} onClick={onCancel}>Voltar ao login</Button>
          </>
        )}
      </section>
    </main>
  )
}
