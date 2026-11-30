import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  atualizarEstrategiaEstoque,
  atualizarEstrategiaExpedicao,
  atualizarEstrategiaPedido,
  atualizarEstrategiaRecebimento,
  obterEstrategiaEstoque,
  obterEstrategiaExpedicao,
  obterEstrategiaPedido,
  obterEstrategiaRecebimento,
} from '../api/estrategias'
import type {
  EstrategiaEstoqueDto,
  EstrategiaExpedicaoDto,
  EstrategiaPedidoDto,
  EstrategiaRecebimentoDto,
} from '../api/types'

const ESTRATEGIAS_KEY = ['estrategias'] as const

// ---------- Estoque ----------
export function useEstrategiaEstoque() {
  return useQuery<EstrategiaEstoqueDto>({
    queryKey: [...ESTRATEGIAS_KEY, 'estoque'],
    queryFn: () => obterEstrategiaEstoque(),
  })
}

export function useSalvarEstrategiaEstoque() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: EstrategiaEstoqueDto) => atualizarEstrategiaEstoque(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [...ESTRATEGIAS_KEY, 'estoque'] })
    },
  })
}

// ---------- Pedido ----------
export function useEstrategiaPedido() {
  return useQuery<EstrategiaPedidoDto>({
    queryKey: [...ESTRATEGIAS_KEY, 'pedido'],
    queryFn: () => obterEstrategiaPedido(),
  })
}

export function useSalvarEstrategiaPedido() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: EstrategiaPedidoDto) => atualizarEstrategiaPedido(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [...ESTRATEGIAS_KEY, 'pedido'] })
    },
  })
}

// ---------- Recebimento ----------
export function useEstrategiaRecebimento() {
  return useQuery<EstrategiaRecebimentoDto>({
    queryKey: [...ESTRATEGIAS_KEY, 'recebimento'],
    queryFn: () => obterEstrategiaRecebimento(),
  })
}

export function useSalvarEstrategiaRecebimento() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: EstrategiaRecebimentoDto) => atualizarEstrategiaRecebimento(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [...ESTRATEGIAS_KEY, 'recebimento'] })
      queryClient.invalidateQueries({ queryKey: ['coletor-recebimento'] })
    },
  })
}

// ---------- Expedicao ----------
export function useEstrategiaExpedicao() {
  return useQuery<EstrategiaExpedicaoDto>({
    queryKey: [...ESTRATEGIAS_KEY, 'expedicao'],
    queryFn: () => obterEstrategiaExpedicao(),
  })
}

export function useSalvarEstrategiaExpedicao() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: EstrategiaExpedicaoDto) => atualizarEstrategiaExpedicao(body),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: [...ESTRATEGIAS_KEY, 'expedicao'] })
      queryClient.invalidateQueries({ queryKey: ['coletor-saida-status'] })
      queryClient.invalidateQueries({ queryKey: ['coletor-saida'] })
      queryClient.invalidateQueries({ queryKey: ['checkout'] })
    },
  })
}
