import { Button } from './Button'

interface Props {
  pagina: number
  temMais?: boolean
  carregando: boolean
  mudar: (pagina: number) => void
}

export function PaginacaoLista({ pagina, temMais, carregando, mudar }: Props) {
  if (pagina === 0 && !temMais) return null

  return <nav className="filters__actions" aria-label="Paginação da lista">
    <Button variant="secondary" disabled={pagina === 0 || carregando} onClick={() => mudar(pagina - 1)}>
      Anterior
    </Button>
    <span aria-live="polite">Página {pagina + 1}</span>
    <Button variant="secondary" disabled={!temMais || carregando} onClick={() => mudar(pagina + 1)}>
      Próxima
    </Button>
  </nav>
}
