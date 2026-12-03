import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  atualizarProduto,
  criarProduto,
  excluirProduto,
  listarPaginaProdutos,
  reativarProduto,
} from '../api/produtos'
import type { CadastroProdutoRequest } from '../api/types'

const PRODUTOS_KEY = ['produtos'] as const

/** Lista produtos. Por padrao apenas os ativos (filtro ativo=true). */
export function useProdutos(ativo: boolean | undefined, pagina: number, busca: string) {
  return useQuery({
    queryKey: [...PRODUTOS_KEY, { ativo, pagina, busca }],
    queryFn: () => listarPaginaProdutos(ativo, pagina, busca),
  })
}

export function useCriarProduto() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CadastroProdutoRequest) => criarProduto(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
    },
  })
}

export function useAtualizarProduto() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (params: { id: number; body: CadastroProdutoRequest }) =>
      atualizarProduto(params.id, params.body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
      queryClient.invalidateQueries({ queryKey: ['recebimentos'] })
      queryClient.invalidateQueries({ queryKey: ['coletor-saida'] })
    },
  })
}

export function useExcluirProduto() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => excluirProduto(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
    },
  })
}

export function useReativarProduto() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: number) => reativarProduto(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: PRODUTOS_KEY })
    },
  })
}
