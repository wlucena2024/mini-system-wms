import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  atualizarUnidade,
  criarUnidade,
  excluirUnidade,
  listarUnidades,
} from '../api/unidades'
import type { CadastroUnidadeRequest, UnidadeResponse } from '../api/types'

const UNIDADES_KEY = ['unidades'] as const

export function useUnidades() {
  return useQuery<UnidadeResponse[]>({
    queryKey: UNIDADES_KEY,
    queryFn: listarUnidades,
  })
}

export function useCriarUnidade() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CadastroUnidadeRequest) => criarUnidade(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: UNIDADES_KEY })
    },
  })
}

export function useAtualizarUnidade() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (params: { id: number; body: CadastroUnidadeRequest }) =>
      atualizarUnidade(params.id, params.body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: UNIDADES_KEY })
      queryClient.invalidateQueries({ queryKey: ['produtos'] })
      queryClient.invalidateQueries({ queryKey: ['recebimentos'] })
    },
  })
}

export function useExcluirUnidade() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => excluirUnidade(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: UNIDADES_KEY })
    },
  })
}
