import type { ArmazemResponse, StatusArmazem } from '../api/authTypes'

export const rotulosUnidade: Record<StatusArmazem, string> = {
  ATIVO: 'Ativo', SUSPENSO: 'Suspenso', INATIVO: 'Inativo',
}

export const classeSituacaoUnidade: Record<StatusArmazem, string> = {
  ATIVO: 'badge badge--success', SUSPENSO: 'badge badge--warning', INATIVO: 'badge badge--neutral',
}

export function unidadePrecisaAtencao({ status, supervisorLogin }: ArmazemResponse) {
  return status === 'SUSPENSO' || (status === 'ATIVO' && !supervisorLogin)
}

const rotulosHistorico: Record<string, string> = {
  UNIDADE_CRIADA: 'Unidade cadastrada', UNIDADE_EDITADA: 'Cadastro alterado',
  UNIDADE_SUSPENSA: 'Unidade suspensa', UNIDADE_INATIVADA: 'Unidade inativada',
  UNIDADE_REATIVADA: 'Unidade reativada', UNIDADE_EXCLUIDA: 'Unidade excluída',
  SENHA_SUPERVISOR_REDEFINIDA: 'Senha do supervisor redefinida', OPERADOR_CRIADO: 'Operador cadastrado',
  OPERADOR_EDITADO: 'Cadastro do operador alterado', OPERADOR_BLOQUEADO: 'Operador inativado', OPERADOR_ATIVADO: 'Operador ativado',
  OPERADOR_SUSPENSO: 'Operador suspenso', DELEGACAO_ALTERADA: 'Permissão de gestão alterada',
  PERMISSOES_TELAS_ALTERADAS: 'Permissões de tela alteradas',
  FUNCOES_OPERACIONAIS_ALTERADAS: 'Funções operacionais alteradas',
  SENHA_OPERADOR_REDEFINIDA: 'Senha do operador redefinida',
}

export const nomeAcaoAdmin = (acao: string) => rotulosHistorico[acao] ?? acao
