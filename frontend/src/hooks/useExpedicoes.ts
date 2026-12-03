import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { statusColetoresSaida } from '../api/coletorSaida'
import {
  cancelarExpedicao,
  criarExpedicao,
  editarExpedicao,
  expedir,
  listarExpedicoes,
} from '../api/expedicoes'
import type { CadastroExpedicaoRequest, EdicaoExpedicaoRequest, ExpedicaoResponse } from '../api/types'

const EXPEDICOES_KEY = ['expedicoes'] as const
const PRODUTOS_KEY = ['produtos'] as const

export function useExpedicoes() {
  return useQuery<ExpedicaoResponse[]>({
    queryKey: EXPEDICOES_KEY,
    queryFn: listarExpedicoes,
  })
}

export function useStatusColetoresSaida(habilitado = true) {
  return useQuery({ queryKey: ['coletor-saida-status'], queryFn: statusColetoresSaida, enabled: habilitado })
}

export function invalidarAcompanhamentoSaida(queryClient: ReturnType<typeof useQueryClient>) {
  void queryClient.invalidateQueries({ queryKey: ['dashboard', 'pedidos'] })
  void queryClient.invalidateQueries({ queryKey: ['fila-operacional'] })
}

/** Invalida expedicoes e produtos (expedir/cancelar mexem nos saldos). */
export function invalidarExpedicoes(queryClient: ReturnType<typeof useQueryClient>) {
  queryClient.invalidateQueries({ queryKey: EXPEDICOES_KEY })
  queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
  queryClient.invalidateQueries({ queryKey: ['pedidos'] })
  queryClient.invalidateQueries({ queryKey: ['movimentacoes'] })
  queryClient.invalidateQueries({ queryKey: ['alertas'] })
  queryClient.invalidateQueries({ queryKey: ['coletor-saida'] })
  queryClient.invalidateQueries({ queryKey: ['checkout'] })
  queryClient.invalidateQueries({ queryKey: ['coletor-saida-status'] })
  invalidarAcompanhamentoSaida(queryClient)
}

export function useCriarExpedicao() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CadastroExpedicaoRequest) => criarExpedicao(body),
    onSuccess: () => invalidarExpedicoes(queryClient),
  })
}

export function useExpedir() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => expedir(id),
    onSuccess: () => invalidarExpedicoes(queryClient),
  })
}

export function useCancelarExpedicao() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => cancelarExpedicao(id),
    onSuccess: () => invalidarExpedicoes(queryClient),
  })
}

export function useEditarExpedicao() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: EdicaoExpedicaoRequest }) => editarExpedicao(id, body),
    onSuccess: () => invalidarExpedicoes(queryClient),
  })
}
