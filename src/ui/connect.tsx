import { useEffect, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ArrowRight, Check, LockKeyhole, Monitor, Moon, Smartphone, Sun, Wifi } from 'lucide-react'
import '@fontsource-variable/inter/index.css'
import { native, phoneBridge } from '@widixo/core/ui/phone'
import { Wordmark } from '@widixo/core/ui/Brand'
import { setTheme, useTheme } from '@widixo/core/ui/theme'
import './appearance'
import {
  browserRequest,
  checkStatus,
  HostUnavailable,
  pairBrowser,
  type PairStatus,
} from '@widixo/core/ui/browser'
import { browserName, BrowserInstall, webCompanion } from '@widixo/core/ui/browser-install'
import '@widixo/core/ui/connect.css'
import '@widixo/core/ui/theme-light.css'
import './pair-theme.css'

const container = document.getElementById('root')!
const root = createRoot(container)
const wait = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))
const request = webCompanion ? browserRequest : native
function Connect() {
  const light = useTheme() === 'light'
  const modeLabel = light ? 'Switch to dark mode' : 'Switch to light mode'
  const [address, setAddress] = useState('')
  const [name, setName] = useState(browserName)
  const [busy, setBusy] = useState(true)
  const [error, report] = useState('')
  const [code, setCode] = useState('')
  const [saved, showSaved] = useState(false)
  const [updating, setUpdating] = useState(false)
  const attempt = useRef(0)
  async function cancel() {
    attempt.current++
    setBusy(true)
    try {
      await request('disconnect')
      showSaved(false)
      report('')
    } catch {
      showSaved(true)
      report('Reconnect to the desktop to forget this device, or remove it in desktop Settings.')
    } finally {
      setBusy(false)
      setCode('')
    }
  }
  async function pair(resume = false) {
    const current = ++attempt.current
    setBusy(true)
    report('')
    try {
      let first: PairStatus | undefined
      if (webCompanion) {
        first = resume ? await checkStatus() : await pairBrowser(name.trim())
        if (current !== attempt.current) return
        if (resume && first.status === 'denied') {
          showSaved(false)
          return
        }
      } else if (resume) {
        const previous = await native('resume')
        if (!previous) return
        showSaved(true)
        setAddress(previous.address)
      } else {
        const value = address
          .trim()
          .replace(/^https:\/\//i, '')
          .replace(/\/$/, '')
        const { code } = await native('connect', {
          address: value.includes(':') && !value.endsWith(']') ? value : value + ':49461',
        })
        if (current !== attempt.current) return
        setCode(code)
      }
      while (current === attempt.current) {
        const state: PairStatus & { certificateChanged?: boolean } = first ?? (await request('status'))
        first = undefined
        if (current !== attempt.current) return
        if (state.status === 'connected') {
          setCode('')
          setUpdating(true)
          const reload = !webCompanion && (await native('syncUi'))
          if (current !== attempt.current) return
          if (reload) {
            location.reload()
            return
          }
          window.widixo = await phoneBridge(request)
          if (current !== attempt.current) return
          root.unmount()
          try {
            await import('@widixo/core/ui/main')
          } catch {
            // The host can restart after pairing and before the editor bundle
            // arrives. Reload the shell to pick up the current version.
            createRoot(container).render(
              <main className="link-lost">
                <span role="alert">The editor couldn’t load. Check the desktop connection.</span>
                <button onClick={() => location.reload()}>Retry</button>
              </main>,
            )
          }
          return
        }
        if (state.status === 'busy') {
          setCode('')
          showSaved(true)
          report('Another device is using Widixo. Reconnect when it disconnects.')
          return
        }
        if (!webCompanion && state.certificateChanged) {
          showSaved(false)
          setCode('')
          report(
            'The desktop certificate changed. If you switched profiles, verify the address and tap Connect to compare codes again.',
          )
          return
        }
        if (state.status !== 'pending') {
          showSaved(false)
          throw new Error('Pairing ended. Start a new request and approve it on the desktop.')
        }
        if (state.code) setCode(state.code)
        await wait(900)
      }
    } catch (e) {
      if (current !== attempt.current) return
      const message = e instanceof Error ? e.message : String(e)
      if (e instanceof HostUnavailable) showSaved(true)
      if (!webCompanion && message.startsWith('Couldn’t verify this desktop.')) showSaved(false)
      report(
        webCompanion ||
          /^(Invalid|Enter|Another|Pairing|Use |Couldn’t verify this desktop\.)/.test(message)
          ? message
          : 'Can’t reach Widixo. Start the host in the active desktop profile and check the address and network.',
      )
      setCode('')
    } finally {
      if (current === attempt.current) {
        setUpdating(false)
        setBusy(false)
      }
    }
  }
  useEffect(() => {
    void pair(true)
  }, [])
  window.cutlineBack = () => {
    if (code) {
      void cancel()
      return true
    }
    return false
  }
  return (
    <main className={webCompanion ? 'pairing web-pairing' : 'pairing'}>
      <div className="pair-shell">
        <div className="pair-brand">
          <Wordmark size={34} />
          <button
            type="button"
            className="pair-theme"
            title={modeLabel}
            aria-label={modeLabel}
            onClick={() => setTheme(light ? 'dark' : 'light')}
          >
            {light ? <Moon size={20} /> : <Sun size={20} />}
          </button>
        </div>
        <section className="pair-form">
          <div className="pair-art" aria-hidden>
            <div className="pair-screen">
              <Monitor size={40} />
            </div>
            <div className="pair-track">
              <i />
              <i />
              <i />
              <i />
              <i />
            </div>
            <div className="pair-screen phone">
              <Smartphone size={38} />
              <span>{code ? <Check size={15} /> : <Wifi size={15} />}</span>
            </div>
          </div>
          <h1>{code ? 'Compare the code' : saved ? 'Reconnect to Widixo' : 'Pair with your desktop'}</h1>
          {code ? (
            <>
              <p>
                Approve this {webCompanion ? 'device' : 'phone'} in Widixo on your computer only if both
                screens show the same code.
              </p>
              <div className="pair-code">
                {code.slice(0, 5)} {code.slice(5)}
              </div>
              <div className="pair-wait" role="status">
                Waiting for approval…
              </div>
              <button type="button" className="pair-minor" onClick={cancel}>
                Cancel request
              </button>
            </>
          ) : (
            <form
              onSubmit={(e) => {
                e.preventDefault()
                if (!busy) void pair(saved)
              }}
            >
              {webCompanion ? (
                <>
                  <p>
                    {saved
                      ? 'Keep this device on the same network as your computer.'
                      : 'Choose a name you’ll recognize when you approve this device in Widixo on your computer.'}
                  </p>
                  {!saved && (
                    <>
                      <label htmlFor="device-name">Device name</label>
                      <input
                        id="device-name"
                        type="text"
                        value={name}
                        readOnly={busy}
                        onChange={(e) => setName(e.target.value)}
                        autoComplete="off"
                        spellCheck={false}
                        maxLength={48}
                        enterKeyHint="go"
                        placeholder="My tablet"
                        required
                      />
                    </>
                  )}
                </>
              ) : (
                <>
                  <p>
                    Open <b>Settings</b> in Widixo on your computer. Search for <b>companion</b> and
                    choose <b>Start host</b>.
                  </p>
                  <label htmlFor="host-address">Desktop address</label>
                  <input
                    type="text"
                    inputMode="url"
                    spellCheck="false"
                    autoCapitalize="off"
                    id="host-address"
                    enterKeyHint="go"
                    value={address}
                    placeholder="desktop.example.org:49461"
                    readOnly={saved || busy}
                    onChange={(e) => setAddress(e.target.value)}
                  />
                </>
              )}
              {error && (
                <div className="pair-error" role="alert">
                  {error}
                </div>
              )}
              <button
                className="pair-submit"
                type="submit"
                disabled={busy || (!saved && !(webCompanion ? name : address).trim())}
              >
                {updating ? 'Syncing editor…' : busy ? 'Connecting…' : saved ? 'Reconnect' : 'Connect'}
                <ArrowRight size={21} />
              </button>
              {saved && (
                <button type="button" disabled={busy} className="pair-minor" onClick={cancel}>
                  Forget this host
                </button>
              )}
            </form>
          )}
          {!code && webCompanion && <BrowserInstall />}
        </section>
        <div className="pair-footer">
          <LockKeyhole size={15} />{' '}
          {webCompanion ? location.host : 'Encrypted connection to your computer'}
        </div>
      </div>
    </main>
  )
}
root.render(<Connect />)
