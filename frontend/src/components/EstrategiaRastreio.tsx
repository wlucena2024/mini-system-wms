import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Hash } from 'lucide-react'
import { get, put } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { temPermissaoTela } from '../auth/permissoesTelas'
import { Button } from './Button'

interface Configuracao { automatico: boolean; prefixo: string; proximo: number; digitos: number }
const BASE = '/estrategias/rastreio'
const CHAVE = ['estrategias', 'rastreio']

export function EstrategiaRastreio() {
  const { usuario } = useAuth()
  const editar = temPermissaoTela(usuario, 'ESTRATEGIAS_EDITAR')
  const cache = useQueryClient()
  const consulta = useQuery({ queryKey: CHAVE, queryFn: () => get<Configuracao>(BASE) })
  const salvar = useMutation({
    mutationFn: (dados: Configuracao) => put<Configuracao>(BASE, dados),
    onSuccess: (dados) => cache.setQueryData(CHAVE, dados),
    onError: () => cache.invalidateQueries({ queryKey: CHAVE }),
  })
  const cfg = consulta.data
  return <section className="panel">
    <h2 className="panel__title"><Hash size={19} /> Rastreio sequencial</h2>
    <p className="field__hint">Quando o campo de rastreio ficar em branco na criação da carga, o PonteWMS usa esta sequência.</p>
    {consulta.isPending && <p role="status">Carregando sequência…</p>}
    {(consulta.error || salvar.error) && <p role="alert" className="field-error">{(consulta.error ?? salvar.error)?.message}</p>}
    {cfg && <form className="form" key={`${cfg.prefixo}:${cfg.proximo}:${cfg.automatico}:${cfg.digitos}`} onSubmit={(e) => {
      e.preventDefault()
      if (!editar) return
      const campos = new FormData(e.currentTarget)
      salvar.mutate({ automatico: campos.has('automatico'), prefixo: String(campos.get('prefixo')).trim(),
        proximo: Number(campos.get('proximo')), digitos: Number(campos.get('digitos')) })
    }}>
      <label><input type="checkbox" name="automatico" defaultChecked={cfg.automatico} disabled={!editar} /> Gerar código automaticamente</label>
      <div className="filters">
        <label className="field"><span className="field__label">Prefixo</span>
          <input className="field__input" name="prefixo" maxLength={16} pattern="[A-Za-z][A-Za-z0-9\u002D]{0,15}"
            defaultValue={cfg.prefixo} readOnly={!editar} required />
        </label>
        <label className="field"><span className="field__label">Próximo número</span>
          <input className="field__input" name="proximo" type="number" min={cfg.proximo} max={1_000_000_000_000}
            defaultValue={cfg.proximo} readOnly={!editar} required />
        </label>
        <label className="field"><span className="field__label">Mínimo de dígitos</span>
          <input className="field__input" name="digitos" type="number" min={1} max={12}
            defaultValue={cfg.digitos} readOnly={!editar} required />
        </label>
      </div>
      {cfg.automatico && <p>Próximo código previsto <strong>{cfg.prefixo}{String(cfg.proximo).padStart(cfg.digitos, '0')}</strong></p>}
      {salvar.isSuccess && <p role="status">Sequência atualizada.</p>}
      {editar && <div className="filters__actions"><Button type="submit" loading={salvar.isPending}>Salvar sequência</Button></div>}
    </form>}
  </section>
}
