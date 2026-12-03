import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  cancelarRecebimento,
  confirmarRecebimento,
  criarRecebimento,
  editarRecebimento,
  listarRecebimentos,
  obterStatusColetor,
} from '../api/recebimentos'
import type { CadastroRecebimentoRequest, RecebimentoResponse } from '../api/types'

const RECEBIMENTOS_KEY = ['recebimentos'] as const
const PRODUTOS_KEY = ['produtos'] as const

export function useRecebimentos() {
  return useQuery<RecebimentoResponse[]>({
    queryKey: RECEBIMENTOS_KEY,
    queryFn: listarRecebimentos,
  })
}

export function useStatusColetor(habilitado = true) {
  return useQuery({
    queryKey: ['coletor-recebimento'],
    queryFn: obterStatusColetor,
    enabled: habilitado,
  })
}

/** Invalida recebimentos e produtos (confirmar/cancelar mexem nos saldos). */
export function invalidarRecebimentos(queryClient: ReturnType<typeof useQueryClient>) {
  queryClient.invalidateQueries({ queryKey: RECEBIMENTOS_KEY })
  queryClient.invalidateQueries({ queryKey: ['previsoes-recebimento'] })
  queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
  queryClient.invalidateQueries({ queryKey: ['movimentacoes'] })
  queryClient.invalidateQueries({ queryKey: ['financeiro'] })
  queryClient.invalidateQueries({ queryKey: ['alertas'] })
}

export function useCriarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ body, chave }: { body: CadastroRecebimentoRequest; chave: string }) => criarRecebimento(body, chave),
    onSuccess: () => invalidarRecebimentos(queryClient),
  })
}

export function useConfirmarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => confirmarRecebimento(id),
    onSuccess: () => invalidarRecebimentos(queryClient),
  })
}

export function useCancelarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => cancelarRecebimento(id),
    onSuccess: () => invalidarRecebimentos(queryClient),
  })
}

export function useEditarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: CadastroRecebimentoRequest }) => editarRecebimento(id, body),
    onSuccess: () => invalidarRecebimentos(queryClient),
  })
}
