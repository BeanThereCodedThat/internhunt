import { createContext, useContext, useState, useEffect } from 'react'
import { getToken, fetchMe, login as apiLogin, register as apiRegister, logout as apiLogout } from './api'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!getToken()) { setLoading(false); return }
    fetchMe()
      .then(setUser)
      .catch(() => setUser(null)) // invalid/expired token — fetchMe's 401 already cleared it
      .finally(() => setLoading(false))
  }, [])

  async function login(email, password) {
    const u = await apiLogin(email, password)
    setUser(u)
    return u
  }

  async function register(name, email, password) {
    const u = await apiRegister(name, email, password)
    setUser(u)
    return u
  }

  function logout() {
    apiLogout()
    setUser(null)
  }

  // Re-pulls the current user from the server — used after an action that
  // changes something on the user record server-side but doesn't go
  // through login/register (e.g. phone verification), so the UI reflects
  // it immediately instead of needing a full page reload.
  async function refreshUser() {
    const u = await fetchMe()
    setUser(u)
    return u
  }

  return (
    <AuthContext.Provider value={{ user, loading, login, register, logout, refreshUser }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within an AuthProvider')
  return ctx
}
