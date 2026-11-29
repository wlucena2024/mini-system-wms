import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  cancelarExpedicao,
  criarExpedicao,
  expedir,
  listarExpedicoes,
} from '../api/expedicoes'
import type { CadastroExpedicaoRequest, ExpedicaoResponse } from '../api/types'

const EXPEDICOES_KEY = ['expedicoes'] as const
const PRODUTOS_KEY = ['produtos'] as const

export function useExpedicoes() {
  return useQuery<ExpedicaoResponse[]>({
    queryKey: EXPEDICOES_KEY,
    queryFn: listarExpedicoes,
  })
}

/** Invalida expedicoes e produtos (expedir/cancelar mexem nos saldos). */
function invalidar(queryClient: ReturnType<typeof useQueryClient>) {
  queryClient.invalidateQueries({ queryKey: EXPEDICOES_KEY })
  queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
}

export function useCriarExpedicao() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CadastroExpedicaoRequest) => criarExpedicao(body),
    onSuccess: () => invalidar(queryClient),
  })
}

export function useExpedir() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => expedir(id),
    onSuccess: () => invalidar(queryClient),
  })
}

export function useCancelarExpedicao() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => cancelarExpedicao(id),
    onSuccess: () => invalidar(queryClient),
  })
}
