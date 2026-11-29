import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  atualizarArmazem,
  criarArmazem,
  excluirArmazem,
  inativarArmazem,
  listarArmazens,
  reativarArmazem,
  suspenderArmazem,
} from '../api/armazens'
import type { ArmazemRequest, ArmazemResponse } from '../api/authTypes'

const ARMAZENS_KEY = ['admin', 'armazens'] as const

export function useArmazens() {
  return useQuery<ArmazemResponse[]>({
    queryKey: ARMAZENS_KEY,
    queryFn: () => listarArmazens(),
  })
}

/** Invalida a lista apos qualquer alteracao. */
function useInvalidarArmazens() {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: ARMAZENS_KEY })
}

export function useCriarArmazem() {
  const invalidar = useInvalidarArmazens()
  return useMutation({
    mutationFn: (body: ArmazemRequest) => criarArmazem(body),
    onSuccess: invalidar,
  })
}

export function useAtualizarArmazem() {
  const invalidar = useInvalidarArmazens()
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: ArmazemRequest }) => atualizarArmazem(id, body),
    onSuccess: invalidar,
  })
}

export function useSuspenderArmazem() {
  const invalidar = useInvalidarArmazens()
  return useMutation({
    mutationFn: ({ id, motivo }: { id: number; motivo: string }) => suspenderArmazem(id, motivo),
    onSuccess: invalidar,
  })
}

export function useInativarArmazem() {
  const invalidar = useInvalidarArmazens()
  return useMutation({
    mutationFn: ({ id, motivo }: { id: number; motivo: string }) => inativarArmazem(id, motivo),
    onSuccess: invalidar,
  })
}

export function useReativarArmazem() {
  const invalidar = useInvalidarArmazens()
  return useMutation({
    mutationFn: (id: number) => reativarArmazem(id),
    onSuccess: invalidar,
  })
}

export function useExcluirArmazem() {
  const invalidar = useInvalidarArmazens()
  return useMutation({
    mutationFn: (id: number) => excluirArmazem(id),
    onSuccess: invalidar,
  })
}
