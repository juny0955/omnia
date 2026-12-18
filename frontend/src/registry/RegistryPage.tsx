import '../styles/platform.css'
import './registry.css'
import { Info } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { PageHeader } from '../components/PageHeader.tsx'

export type Asset = { id: string; type: string; name: string; target: string; description: string | null; version: number; isDefault: boolean }
type FileEntry = { path: string; content: string }
type Version = { version: number; createdAt: string }
type Content = Version & { files: FileEntry[] }
const path = '/api/admin/assets'
const types = ['SKILL', 'INSTRUCTION', 'MCP', 'HOOK', 'PLUGIN']
const targets = ['COMMON', 'CLAUDE_CODE', 'CODEX']
export const typeLabels: Record<string, string> = { SKILL: '스킬', INSTRUCTION: '지침', MCP: 'MCP', HOOK: '훅', PLUGIN: '플러그인' }
export const targetLabels: Record<string, string> = { COMMON: '공통', CLAUDE_CODE: 'Claude Code', CODEX: 'Codex' }

function validate(files: FileEntry[]) {
  if (!files.length || files.length > 50) throw new Error('파일은 1개 이상 50개 이하여야 합니다.')
  const paths = new Set<string>()
  for (const file of files) {
    if (!file.path.trim() || file.path.startsWith('/') || file.path.includes('\\') || file.path.includes('\0') || /^[a-z]:/i.test(file.path) || file.path.split('/').some(p => !p || p === '.' || p === '..')) throw new Error(`잘못된 상대 경로: ${file.path}`)
    if (paths.has(file.path)) throw new Error(`중복된 경로: ${file.path}`)
    if (Array.from(file.content).length > 100000) throw new Error(`${file.path}: 파일당 100,000자까지 허용됩니다.`)
    paths.add(file.path)
  }
}

const commonHookEvents = ['SessionStart', 'SessionEnd', 'UserPromptSubmit', 'PreToolUse', 'PostToolUse', 'PermissionRequest', 'SubagentStart', 'SubagentStop', 'PreCompact', 'PostCompact', 'Stop', 'Interrupt']
const commonHookFields = ['command', 'timeout', 'statusMessage', 'async']
const hookSummaries: Record<string, string> = {
  COMMON: 'Claude Code와 Codex에 함께 설치됩니다.',
  CLAUDE_CODE: 'Claude Code settings.json의 hooks에 들어갈 JSON입니다.',
  CODEX: 'Codex hooks.json의 hooks에 들어갈 JSON입니다.',
}
const hookPlaceholders: Record<string, string> = {
  COMMON: '{\n  "PreToolUse": [{\n    "matcher": "Bash",\n    "hooks": [{\n      "type": "command",\n      "command": "python3 {{dir}}/guard.py"\n    }]\n  }]\n}',
  CODEX: '{\n  "PreToolUse": [{\n    "matcher": "Bash",\n    "hooks": [{\n      "type": "command",\n      "command": "python3 {{dir}}/guard.py"\n    }]\n  }]\n}',
  CLAUDE_CODE: '{\n  "PreToolUse": [{\n    "matcher": "Bash",\n    "hooks": [{\n      "type": "command",\n      "command": "python3",\n      "args": ["{{dir}}/guard.py"]\n    }]\n  }]\n}',
}
const pluginApplyNotes: Record<string, string> = {
  COMMON: 'Claude Code는 /reload-plugins 또는 새 세션에서, Codex는 새 세션에서 적용되고 포함된 훅은 /hooks에서 승인해야 실행됩니다.',
  CLAUDE_CODE: '설치 후 /reload-plugins 또는 새 세션에서 적용됩니다.',
  CODEX: '새 세션에서 적용되고, 포함된 훅은 /hooks에서 승인해야 실행됩니다.',
}

function Chips({ items }: { items: string[] }) {
  return <ul className="registry-chips">{items.map(item => <li key={item} className="registry-code-chip">{item}</li>)}</ul>
}

function HookRules({ target }: { target: string }) {
  return <details className="registry-rules">
    <summary>{target === 'COMMON' ? '공통 훅 규칙' : `${targetLabels[target]} 훅 규칙`}</summary>
    <div className="registry-rules-body">
      {target === 'COMMON' && <>
        <div><span className="registry-rules-label">허용 이벤트 {commonHookEvents.length}개</span><Chips items={commonHookEvents} /></div>
        <div><span className="registry-rules-label">허용 필드 (command 훅만)</span><Chips items={commonHookFields} /></div>
        <p className="registry-hint">tool_input 형식이 도구마다 달라서(Codex는 apply_patch 패치, Claude Code는 file_path·old_string) 스크립트가 둘 다 처리해야 합니다.</p>
      </>}
      {target === 'CODEX' && <p className="registry-hint">command 유형만 실행됩니다.</p>}
      <p className="registry-hint">스크립트 경로는 <code className="mono">{'{{dir}}'}</code>로 적습니다.</p>
    </div>
  </details>
}

function Callout({ children }: { children: string }) {
  return <p className="registry-callout" role="note"><Info size={16} aria-hidden="true" /><span>{children}</span></p>
}

function Editor({ asset, initial, onClose, onSaved }: { asset?: Asset; initial: FileEntry[]; onClose: () => void; onSaved: () => void }) {
  const [files, setFiles] = useState(initial)
  const [type, setType] = useState('SKILL')
  const [target, setTarget] = useState('COMMON')
  const [instructionContent, setInstructionContent] = useState(() => asset?.type === 'INSTRUCTION' ? initial.find(file => file.path === 'INSTRUCTION.md')?.content ?? '' : '')
  const [hookContent, setHookContent] = useState(() => asset?.type === 'HOOK' ? initial.find(file => file.path === 'hooks.json')?.content ?? '' : '')
  const [pluginFields, setPluginFields] = useState(() => {
    if (asset?.type === 'PLUGIN') {
      try {
        const data = JSON.parse(initial.find(file => file.path === 'plugin.json')?.content ?? '{}')
        return { name: data.marketplace?.name ?? '', source: data.marketplace?.source ?? '', plugin: data.plugin ?? '' }
      } catch { return { name: '', source: '', plugin: '' } }
    }
    return { name: '', source: '', plugin: '' }
  })
  const [scripts, setScripts] = useState<FileEntry[]>(() => asset?.type === 'HOOK' ? initial.filter(file => file.path !== 'hooks.json') : [])
  const [scriptError, setScriptError] = useState('')
  const isInstruction = (asset?.type ?? type) === 'INSTRUCTION'
  const isHook = (asset?.type ?? type) === 'HOOK'
  const isPlugin = (asset?.type ?? type) === 'PLUGIN'
  const hookTarget = asset?.target ?? target
  function update(index: number, patch: Partial<FileEntry>) { setFiles(files.map((f, i) => i === index ? { ...f, ...patch } : f)) }
  return <FormDialog title={asset ? `${asset.name} 새 버전` : '자산 등록'} wide submitLabel={asset ? '게시' : '등록'} onClose={onClose} onSubmit={async form => {
    const submittedFiles = isInstruction ? [{ path: 'INSTRUCTION.md', content: instructionContent }] : isHook ? [{ path: 'hooks.json', content: hookContent }, ...scripts] : isPlugin ? [{ path: 'plugin.json', content: JSON.stringify({ marketplace: { name: pluginFields.name, source: pluginFields.source }, plugin: pluginFields.plugin }, null, 2) }] : files
    if (isPlugin && (!pluginFields.name.trim() || !pluginFields.source.trim() || !pluginFields.plugin.trim())) throw new Error('플러그인 정보를 모두 입력하세요.')
    if (isInstruction && !instructionContent.trim()) throw new Error('지침 본문을 입력하세요.')
    if (isInstruction && (instructionContent.includes('<!-- omnia:begin -->') || instructionContent.includes('<!-- omnia:end -->'))) throw new Error('지침 본문에 Omnia 영역 표시를 포함할 수 없습니다.')
    if (isHook) {
      if (!hookContent.trim()) throw new Error('훅 설정을 입력하세요.')
      try { JSON.parse(hookContent) } catch { throw new Error('훅 설정이 올바른 JSON이 아닙니다.') }
    }
    validate(submittedFiles)
    if (asset) await api(`${path}/${asset.id}/versions`, { method: 'POST', body: { files: submittedFiles } })
    else await api(path, { method: 'POST', body: { type, name: form.get('name'), target: form.get('target'), description: form.get('description') || null, files: submittedFiles } })
    onSaved()
  }}>
    {!asset && <>
      <label className="field">이름<input className="input" name="name" required pattern="[a-z0-9]+(-[a-z0-9]+)*" maxLength={100} /></label>
      <label className="field">유형<select className="input" value={type} onChange={e => { setType(e.target.value); setTarget('COMMON') }}>{types.map(t => <option key={t} value={t}>{typeLabels[t]}</option>)}</select></label>
      <label className="field">대상 도구<select className="input" name="target" value={target} onChange={e => setTarget(e.target.value)}>{targets.map(t => <option key={t} value={t}>{targetLabels[t]}</option>)}</select></label>
      <label className="field">설명<input className="input" name="description" maxLength={500} /></label>
    </>}
    {isPlugin ? <>
      <p className="registry-hint">{hookTarget === 'COMMON' ? '두 도구에 각각 설치됩니다.' : `${targetLabels[hookTarget]}에 설치됩니다.`}</p>
      <Callout>{`동기화하면 확인 없이 설치됩니다. 믿을 수 있는 출처만 등록하세요. ${pluginApplyNotes[hookTarget]}`}</Callout>
      <label className="field">마켓플레이스 이름<input className="input" value={pluginFields.name} placeholder="ponytail" onChange={e => setPluginFields({ ...pluginFields, name: e.target.value })} /></label>
      <label className="field">마켓플레이스 출처<input className="input" value={pluginFields.source} placeholder="dietrichgebert/ponytail" onChange={e => setPluginFields({ ...pluginFields, source: e.target.value })} /><span className="registry-hint">GitHub owner/repo, git URL, marketplace.json URL · #ref로 고정{hookTarget === 'COMMON' && '. 저장소에 두 도구용 마켓플레이스가 모두 있어야 하고, 없는 쪽에는 설치되지 않습니다.'}</span></label>
      <label className="field">플러그인 이름<input className="input" value={pluginFields.plugin} placeholder="ponytail" onChange={e => setPluginFields({ ...pluginFields, plugin: e.target.value })} /></label>
    </> : isInstruction ? <>
      <p className="note">본문은 100,000자까지 입력할 수 있습니다.</p>
      <label className="field">본문<textarea className="input mono" rows={8} value={instructionContent} onChange={e => setInstructionContent(e.target.value)} /></label>
      <div className="actions"><label className="button button-secondary">텍스트 파일 업로드<input type="file" hidden onChange={async e => { const input = e.currentTarget; const file = input.files?.[0]; input.value = ''; if (file) setInstructionContent(await file.text()) }} /></label></div>
    </> : isHook ? <>
      <p className="registry-hint">{hookSummaries[hookTarget]}</p>
      {hookTarget !== 'CLAUDE_CODE' && <Callout>동기화 후 Codex에서 /hooks로 승인해야 실행됩니다.</Callout>}
      <label className="field">훅 설정<textarea className="input mono" rows={10} value={hookContent} onChange={e => setHookContent(e.target.value)} placeholder={hookPlaceholders[hookTarget]} /></label>
      <HookRules target={hookTarget} />
      <div className="field">스크립트
        {scripts.map(file => <div className="dense-row registry-script-row" key={file.path}><span className="mono">{file.path}</span><button type="button" className="button button-secondary" onClick={() => setScripts(current => current.filter(script => script.path !== file.path))} aria-label={`${file.path} 삭제`}>삭제</button></div>)}
        <div className="actions registry-script-upload"><label className="button button-secondary">스크립트 업로드<input type="file" multiple hidden onChange={async e => {
          const input = e.currentTarget
          const selected = Array.from(input.files ?? [])
          input.value = ''
          const rejected = selected.some(file => file.name === 'hooks.json')
          setScriptError(rejected ? 'hooks.json은 스크립트로 업로드할 수 없습니다.' : '')
          const added = await Promise.all(selected.filter(file => file.name !== 'hooks.json').map(async file => ({ path: file.name, content: await file.text() })))
          setScripts(current => added.reduce((result, file) => [...result.filter(script => script.path !== file.path), file], current))
        }} /></label></div>
        {scriptError && <p className="error" role="alert">{scriptError}</p>}
      </div>
    </> : <>
    <p className="note">상대 경로를 사용하세요. 최대 50개, 파일당 100,000자입니다.</p>
    {files.map((file, i) => <div key={i} className="field">
      <label>경로<input className="input" value={file.path} onChange={e => update(i, { path: e.target.value })} /></label>
      <label>내용<textarea className="input mono" rows={8} value={file.content} onChange={e => update(i, { content: e.target.value })} /></label>
      <div className="actions"><button type="button" className="button button-secondary" onClick={() => setFiles(files.filter((_, n) => n !== i))}>파일 삭제</button></div>
    </div>)}
    <div className="actions"><button type="button" className="button button-secondary" onClick={() => setFiles([...files, { path: '', content: '' }])}>파일 추가</button>
      <label className="button button-secondary">텍스트 파일 업로드<input type="file" multiple hidden onChange={async e => { const selected = Array.from(e.target.files ?? []); const added = await Promise.all(selected.map(async f => ({ path: f.name, content: await f.text() }))); if (added.length) setFiles(current => [...current.filter(file => file.path !== '' || file.content !== ''), ...added]); e.target.value = '' }} /></label></div>
    </>}
  </FormDialog>
}

function Details({ asset, onClose, onSaved }: { asset: Asset; onClose: () => void; onSaved: () => void }) {
  const versions = useResource<Version[]>(`${path}/${asset.id}/versions`)
  const [content, setContent] = useState<Content | null>(null)
  const [editing, setEditing] = useState(false)
  const [error, setError] = useState('')
  async function load(version: number, edit = false) { try { const result = await api<Content>(`${path}/${asset.id}/versions/${version}`); setContent(result); setEditing(edit); setError('') } catch (e) { setError((e as Error).message) } }
  if (editing && content) return <Editor asset={asset} initial={content.files} onClose={() => setEditing(false)} onSaved={() => { setEditing(false); versions.reload(); onSaved() }} />
  return <Dialog title={`${asset.name} · 버전`} wide onClose={onClose}>
    {versions.error && <p className="error">{versions.error}</p>}{error && <p className="error" role="alert">{error}</p>}
    <div className="actions"><button className="button button-primary" onClick={() => load(asset.version, true)}>새 버전 게시</button><button className="button button-secondary" onClick={onClose}>닫기</button></div>
    <ul className="card-list">{versions.data?.map(v => <li key={v.version}><button className="button button-secondary" onClick={() => load(v.version)}>v{v.version}</button> {new Date(v.createdAt).toLocaleString()}</li>)}</ul>
    {content && <><h3>v{content.version}</h3>{content.files.map(f => <div key={f.path}><h4 className="mono">{f.path}</h4><pre style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{f.content}</pre></div>)}</>}
  </Dialog>
}

export function RegistryPage() {
  const assets = useResource<Asset[]>(path)
  const [create, setCreate] = useState(false)
  const [selected, setSelected] = useState<Asset | null>(null)
  const [defaultAsset, setDefaultAsset] = useState<Asset | null>(null)
  const [deleteAsset, setDeleteAsset] = useState<Asset | null>(null)
  return <div className="platform-page"><PageHeader title="Registry"><button className="button button-primary" onClick={() => setCreate(true)}>자산 등록</button></PageHeader>
    {assets.loading && <p className="note">불러오는 중…</p>}{assets.error && <p className="error" role="alert">{assets.error}</p>}
    {assets.data?.length === 0 && <p className="note">등록된 자산이 없습니다.</p>}
    <p className="note">기본 자산은 새 머신을 만들 때 자동으로 접근이 허용되는 자산입니다.</p>
    {!!assets.data?.length && (
      <div className="table-wrap">
        <table>
          <thead><tr><th>이름</th><th>유형</th><th>대상</th><th>버전</th><th /></tr></thead>
          <tbody>
            {assets.data.map(a => (
              <tr key={a.id}>
                <td className="cell-wrap" data-label="이름">
                  <span className="mono">{a.name}</span>{' '}
                  {a.isDefault && <span className="badge">기본</span>}
                  {a.description && <small>{a.description}</small>}
                </td>
                <td data-label="유형">{typeLabels[a.type] ?? a.type}</td>
                <td data-label="대상">{targetLabels[a.target] ?? a.target}</td>
                <td data-label="버전">v{a.version}</td>
                <td className="row-actions">
                  <div className="actions">
                    <button className="button button-secondary" onClick={() => setSelected(a)} aria-label={`버전 보기 ${a.name} ${typeLabels[a.type] ?? a.type} ${targetLabels[a.target] ?? a.target}`}>
                      버전 보기
                    </button>
                    <button className="button button-danger" onClick={() => setDeleteAsset(a)} aria-label={`${a.name} 삭제`}>삭제</button>
                    <button className="button button-secondary" onClick={() => setDefaultAsset(a)} aria-label={`${a.isDefault ? '기본 해제' : '기본 지정'} ${a.name} ${typeLabels[a.type] ?? a.type} ${targetLabels[a.target] ?? a.target}`}>
                      {a.isDefault ? '기본 해제' : '기본 지정'}
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    )}
    {deleteAsset && <ConfirmDialog
      title="자산 삭제"
      message={`${deleteAsset.name} 자산을 삭제합니다. 모든 버전이 함께 삭제되고, 다음 sync 때 각 머신에서도 지워집니다. 되돌릴 수 없습니다.`}
      confirmLabel="삭제"
      onClose={() => setDeleteAsset(null)}
      onConfirm={async () => { await api(`${path}/${deleteAsset.id}`, { method: 'DELETE' }); assets.reload() }}
    />}
    {defaultAsset && (
      <ConfirmDialog
        title={defaultAsset.isDefault ? '기본 해제' : '기본 지정'}
        message={`${defaultAsset.name} (${typeLabels[defaultAsset.type] ?? defaultAsset.type}, ${targetLabels[defaultAsset.target] ?? defaultAsset.target}) 자산을 ${defaultAsset.isDefault ? '기본 해제하시겠습니까? 앞으로 만드는 머신에는 자동으로 허용되지 않으며, 이미 허용된 머신의 접근은 유지됩니다.' : '기본 지정하시겠습니까? 앞으로 만드는 머신에 자동으로 허용됩니다. 기존 머신은 바뀌지 않으므로 Machines의 자산 접근에서 허용해야 합니다.'}`}
        confirmLabel={defaultAsset.isDefault ? '기본 해제' : '기본 지정'}
        onClose={() => setDefaultAsset(null)}
        onConfirm={async () => {
          await api(`${path}/${defaultAsset.id}/default`, { method: defaultAsset.isDefault ? 'DELETE' : 'PUT' })
          assets.reload()
        }}
      />
    )}
    {create && <Editor initial={[{ path: '', content: '' }]} onClose={() => setCreate(false)} onSaved={assets.reload} />}
    {selected && <Details asset={assets.data?.find(a => a.id === selected.id) ?? selected} onClose={() => setSelected(null)} onSaved={assets.reload} />}
  </div>
}
