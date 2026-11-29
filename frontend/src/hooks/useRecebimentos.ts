import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  cancelarRecebimento,
  confirmarRecebimento,
  criarRecebimento,
  listarRecebimentos,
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

/** Invalida recebimentos e produtos (confirmar/cancelar mexem nos saldos). */
function invalidar(queryClient: ReturnType<typeof useQueryClient>) {
  queryClient.invalidateQueries({ queryKey: RECEBIMENTOS_KEY })
  queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
}

export function useCriarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CadastroRecebimentoRequest) => criarRecebimento(body),
    onSuccess: () => invalidar(queryClient),
  })
}

export function useConfirmarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => confirmarRecebimento(id),
    onSuccess: () => invalidar(queryClient),
  })
}

export function useCancelarRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => cancelarRecebimento(id),
    onSuccess: () => invalidar(queryClient),
  })
}
