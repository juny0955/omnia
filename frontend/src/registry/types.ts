export type Prompt = {
  id: string
  name: string
  description: string | null
  version: number
}

export type PromptAccess = { agentId: string }

export type Agent = { id: string; name: string }

export type PromptVersion = { version: number; body: string; createdAt: string }

export const BODY_MAX = 50_000

export const versionsPath = (id: string) => `/api/admin/prompts/${id}/versions`

// 폼은 줄바꿈을 CRLF로 바꿔 보내서, 그대로 두면 같은 본문도 새 버전이 된다.
export const formBody = (form: FormData) => String(form.get('body')).replaceAll('\r\n', '\n')
