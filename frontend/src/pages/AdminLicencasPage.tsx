import { useMutation, useQuery } from '@tanstack/react-query'
import { ArrowUpRight, RefreshCw, Wallet } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { alterarPrecoLicencas, consultarSaldo, consultarSaque, listarCaixa, sacarCaixa } from '../api/licencas'
import { Button } from '../components/Button'
import { ErrorState } from '../components/ErrorState'
import { HistoricoComprasLicencas, moedaLicenca, SituacaoLicenca } from '../components/LicencasDaUnidade'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { Spinner } from '../components/Spinner'
import { TablePanel } from '../components/TablePanel'

export function AdminLicencasPage() {
  const caixa = useQuery({ queryKey: ['admin', 'licencas-caixa'], queryFn: listarCaixa })
  const dados = caixa.data
  const saldo = useQuery({
    queryKey: ['admin', 'licencas-caixa', 'saldo'],
    queryFn: consultarSaldo,
    enabled: dados?.integrado === true,
    retry: false,
  })
  const [preco, setPreco] = useState('')
  const [valor, setValor] = useState('')
  const [destino, setDestino] = useState('')
  const [senha, setSenha] = useState('')
  const [confirmando, setConfirmando] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState('')
  const conta = dados?.destinos.find((item) => item.id === destino)
  const emConciliacao = dados?.saques.some((item) => item.estado === 'ENVIANDO')
  const atualizar = () => { void caixa.refetch() }
  const salvarPreco = useMutation({
    mutationFn: alterarPrecoLicencas,
    onSuccess: () => { setPreco(''); atualizar() },
  })
  const consultar = useMutation({
    mutationFn: consultarSaque,
    onSettled: () => { atualizar(); void saldo.refetch() },
  })

  function fechar() {
    if (!enviando) {
      setConfirmando(false)
      setSenha('')
    }
  }

  async function confirmarSaque(evento: FormEvent) {
    evento.preventDefault()
    if (enviando || !conta) return
    setErro('')
    setEnviando(true)
    setSenha('')
    try {
      await sacarCaixa(crypto.randomUUID(), Number(valor), conta.id, senha)
      setConfirmando(false)
      setValor('')
    } catch (falha) {
      setErro(falha instanceof Error ? falha.message : 'Não foi possível encaminhar a transferência.')
    } finally {
      setEnviando(false)
      atualizar()
      void saldo.refetch()
    }
  }

  return <section className="admin-page">
    <PageHeader title="Licenças e caixa" icon={Wallet}
      description="Defina o preço das licenças, acompanhe as compras e transfira o saldo da conta Asaas." highlight />
    {caixa.isPending && <Spinner label="Carregando licenças e caixa…" />}
    {caixa.isError && <ErrorState message="Não foi possível consultar o caixa." onRetry={atualizar} />}
    {dados && <>
      <div className="licencas-caixa">
        <section className="panel licencas-caixa__painel" aria-labelledby="licencas-preco">
          <h2 id="licencas-preco">Preço por licença</h2>
          <p>{dados.precoUnitario == null ? 'Preço ainda não configurado' : moedaLicenca(dados.precoUnitario)}</p>
          <form className="licencas-form" onSubmit={(evento) => { evento.preventDefault(); salvarPreco.mutate(Number(preco)) }}>
            <label className="field"><span className="field__label">Novo preço em reais</span>
              <input className="field__input" type="number" step="0.01" min="0.01" max="9999999999.99" required
                value={preco} onChange={(evento) => setPreco(evento.target.value)} />
            </label>
            <Button type="submit" loading={salvarPreco.isPending}>Salvar preço</Button>
            {salvarPreco.error && <p className="field-error" role="alert">{salvarPreco.error.message}</p>}
          </form>
          <span className="cell-sub">O novo preço vale para cobranças futuras.</span>
        </section>

        <section className="panel licencas-caixa__painel" aria-labelledby="licencas-saldo">
          <div className="licencas-caixa__cabecalho">
            <h2 id="licencas-saldo">Saldo disponível no Asaas</h2>
            {dados.integrado && <span className={dados.sandbox ? 'badge badge--warning' : 'badge badge--success'}>
              {dados.sandbox ? 'Homologação' : 'Produção'}
            </span>}
          </div>
          <p>{saldo.data ? moedaLicenca(saldo.data.disponivel) : '—'}</p>
          {!dados.integrado ? <span className="cell-sub">Integração Asaas ainda não configurada.</span> :
            <Button variant="secondary" size="sm" loading={saldo.isFetching} iconLeft={<RefreshCw size={15} aria-hidden="true" />}
              onClick={() => void saldo.refetch()}>Atualizar saldo</Button>}
          {saldo.error && <p className="field-error" role="alert">{saldo.error.message}</p>}
          {dados.integrado && dados.destinos.length === 0 && <span className="cell-sub">Nenhuma conta Pix de recebimento foi configurada.</span>}
          {dados.integrado && dados.destinos.length > 0 && <form className="licencas-form"
            onSubmit={(evento) => { evento.preventDefault(); setErro(''); setConfirmando(true) }}>
            <label className="field"><span className="field__label">Valor do repasse</span>
              <input className="field__input" type="number" step="0.01" min="0.01" max={saldo.data?.disponivel} required
                value={valor} onChange={(evento) => setValor(evento.target.value)} />
            </label>
            <label className="field"><span className="field__label">Conta para receber</span>
              <select className="field__input" required value={destino} onChange={(evento) => setDestino(evento.target.value)}>
                <option value="">Selecione</option>
                {dados.destinos.map((item) => <option key={item.id} value={item.id}>{item.nome} {item.chaveMascarada}</option>)}
              </select>
            </label>
            <Button type="submit" disabled={!saldo.data || emConciliacao}
              iconLeft={<ArrowUpRight size={16} aria-hidden="true" />}>Continuar transferência</Button>
            {emConciliacao && <p className="licencas-alerta">Consulte o repasse em conciliação antes de iniciar outro.</p>}
          </form>}
        </section>
      </div>

      <HistoricoComprasLicencas compras={dados.compras} admin atualizar={atualizar} />
      <TablePanel title="Repasses recentes" count={dados.saques.length}>
        {consultar.error && <p className="field-error" role="alert">{consultar.error.message}</p>}
        {dados.saques.length === 0 ? <p className="licencas-vazio">Nenhum repasse registrado.</p> :
          <table className="table table--cards" role="table">
            <thead><tr><th>Solicitado em</th><th>Destino</th><th>Valor</th><th>Situação</th><th>Ações</th></tr></thead>
            <tbody>{dados.saques.map((saque) => <tr key={saque.id}>
              <td data-label="Solicitado em">{new Date(saque.criadoEm).toLocaleString('pt-BR')}<span className="cell-sub">{saque.administrador}</span></td>
              <td data-label="Destino">{saque.destino === 'CORPORATIVO' ? 'Conta corporativa' : 'Conta pessoal'}</td>
              <td data-label="Valor">{moedaLicenca(saque.valor)}</td>
              <td data-label="Situação"><SituacaoLicenca estado={saque.estado} /></td>
              <td className="table__actions">{['ENVIANDO', 'PROCESSANDO'].includes(saque.estado) &&
                <Button size="sm" variant="ghost" disabled={consultar.isPending} onClick={() => consultar.mutate(saque.id)}>Consultar repasse</Button>}</td>
            </tr>)}</tbody>
          </table>}
      </TablePanel>
    </>}

    <Modal open={confirmando} title="Confirmar repasse Pix" onClose={fechar}
      footer={<><Button variant="secondary" disabled={enviando} onClick={fechar}>Cancelar</Button>
        <Button type="submit" form="confirmar-repasse" loading={enviando} disabled={emConciliacao}>Transferir via Pix</Button></>}>
      <form id="confirmar-repasse" className="form" onSubmit={(evento) => void confirmarSaque(evento)}>
        <p>Transferir <strong>{moedaLicenca(Number(valor))}</strong> para <strong>{conta?.nome} {conta?.chaveMascarada}</strong>.</p>
        {dados?.sandbox && <p className="licencas-alerta">Operação no ambiente de homologação.</p>}
        <label className="field"><span className="field__label">Senha do administrador</span>
          <input className="field__input" type="password" autoComplete="current-password" required maxLength={72}
            value={senha} onChange={(evento) => setSenha(evento.target.value)} />
        </label>
        {erro && <p className="field-error" role="alert">{erro}</p>}
      </form>
    </Modal>
  </section>
}
