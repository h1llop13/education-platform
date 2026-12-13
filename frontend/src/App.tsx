import { PracticeFields, PracticePanel } from './PracticePanel'
import { templates, formatCases, readPractice, type Practice, type Definition } from './practice'
import { FormEvent, useEffect, useMemo, useState } from 'react'
import { EditorDialog } from './EditorDialog'
import { DraftValues } from './draftStorage'
import { LessonText, CodeExample } from './LessonText'
import { createSession } from './session'

type CourseStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'

type Course = {
  id: number
  title: string
  description: string | null
  coverUrl: string | null
  discipline: string | null
  status: CourseStatus
  visibility: 'PUBLIC' | 'PRIVATE'
  authorId: number
  authorName: string
  updatedAt: string | null
}

type User = {
  id: number
  email: string
  fullName: string
  role: 'STUDENT' | 'TEACHER' | 'ADMIN'
}

type AdminUser = User & {
  isActive: boolean
  createdAt: string | null
}

type CourseInvitation = {
  id: number
  email: string
  status: 'PENDING' | 'ACCEPTED' | 'EXPIRED'
  expiresAt: string
  createdAt: string
  token: string | null
}

type CourseMetrics = Record<number, { lessons: number; students: number; averageProgress: number | null }>

type BlockType = 'TEXT' | 'CODE' | 'TEST' | 'IMAGE' | 'VIDEO' | 'FILE' | 'LINK' | 'CALLOUT'

type LessonBlock = {
  id: number
  lessonId: number
  blockType: BlockType
  content: Record<string, unknown>
  orderIndex: number
}

type Lesson = {
  id: number
  courseId: number
  title: string
  description: string | null
  orderIndex: number
  isPublished: boolean
  blocks: LessonBlock[]
  updatedAt: string | null
}

type FileUploadResponse = {
  id: number
  originalFilename: string
  mimeType: string
  sizeBytes: number
  downloadUrl: string
}

type TaskType = 'SINGLE_CHOICE_TEST' | 'SHORT_TEXT' | 'METHOD'

type LearningTask = {
  id: number
  lessonId: number
  lessonBlockId: number
  taskType: TaskType
  practice?: Practice | null
  conditionText: string
  options: string[]
  createdAt: string
}

type TaskEditor = { taskType: TaskType; conditionText: string; correctAnswer: string | null; options: string[]; hasAttempts: boolean; practice?: Definition | null }

type TaskAttemptResponse = {
  id: number
  status: 'CORRECT' | 'INCORRECT'
}

type MyProgressResponse = {
  completedLessonIds: number[]
}

type StudentProgress = {
  userId: number
  fullName: string
  email: string
  completedLessonsCount: number
  totalPublishedLessonsCount: number
  progressPercentage: number
}

type CourseProgress = {
  course: Course
  completedLessons: number
  totalLessons: number
  percentage: number
}

const API_URL = import.meta.env.VITE_API_URL ?? '/api/v1'
const session = createSession(localStorage)

function invitationTokenFromLocation(): string | null {
  return new URLSearchParams(window.location.hash.slice(1)).get('invite') || null
}

function invitationLink(token: string): string {
  return `${window.location.origin}${window.location.pathname}#invite=${encodeURIComponent(token)}`
}

const demoCourses: Course[] = [
  {
    id: 1,
    title: 'Основы Java',
    description: 'От синтаксиса и ООП до первых Spring Boot-приложений.',
    coverUrl: null,
    discipline: 'Программирование',
    status: 'PUBLISHED',
    visibility: 'PUBLIC',
    authorId: 0,
    authorName: 'Вы',
    updatedAt: '2026-11-12T12:00:00',
  },
  {
    id: 2,
    title: 'SQL: запросы и базы данных',
    description: 'Черновик практического курса для второго семестра.',
    coverUrl: null,
    discipline: 'Базы данных',
    status: 'DRAFT',
    visibility: 'PRIVATE',
    authorId: 0,
    authorName: 'Вы',
    updatedAt: '2026-11-10T12:00:00',
  },
  {
    id: 3,
    title: 'Git без паники',
    description: 'Небольшой курс о ветках, коммитах и командной работе.',
    coverUrl: null,
    discipline: 'Инструменты разработчика',
    status: 'DRAFT',
    visibility: 'PUBLIC',
    authorId: 0,
    authorName: 'Вы',
    updatedAt: '2026-11-07T12:00:00',
  },
]

function request<T>(path: string, token?: string, options?: RequestInit): Promise<T> {
  return session.fetch(`${API_URL}${path}`, token, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...options?.headers,
    },
  }).then(async (response) => {
    if (!response.ok) {
      const error = await response.json().catch(() => null)
      throw new Error(error?.errors ? Object.values(error.errors).join('. ') : error?.message ?? 'Не удалось выполнить запрос')
    }
    const body = await response.text()
    return body ? JSON.parse(body) as T : undefined as T
  })
}

async function uploadCourseFile(file: File, courseId: number, token: string): Promise<FileUploadResponse> {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('courseId', String(courseId))

  const response = await session.fetch(`${API_URL}/files`, token, {
    method: 'POST',
    body: formData,
  })
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    throw new Error(error?.message ?? 'Не удалось загрузить файл')
  }
  return response.json() as Promise<FileUploadResponse>
}

function resourceUrl(url: string): string {
  if (/^https?:\/\//i.test(url)) return url
  return `${API_URL.replace(/\/api\/v1$/, '')}${url.startsWith('/') ? url : `/${url}`}`
}

function isProtectedResource(url: string): boolean {
  return url.startsWith('/api/')
}

function inlineResourceUrl(url: string): string {
  return isProtectedResource(url) ? url.replace(/\/download(?=$|[?#])/, '/content') : url
}

function formatDate(value: string | null): string {
  if (!value) return 'сегодня'
  return new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'long' }).format(new Date(value))
}

function statusLabel(status: CourseStatus): string {
  return status === 'PUBLISHED' ? 'Опубликован' : status === 'ARCHIVED' ? 'Архив' : 'Черновик'
}

function App() {
  const [user, setUser] = useState<User | null>(null)
  const [restoring, setRestoring] = useState(Boolean(session.token))
  const token = user ? session.token : null
  const [courses, setCourses] = useState<Course[]>(demoCourses)
  const [metrics, setMetrics] = useState<CourseMetrics>({})
  const [loading, setLoading] = useState(false)
  const [showLogin, setShowLogin] = useState(false)
  const [showRegister, setShowRegister] = useState(false)
  const [showCreateCourse, setShowCreateCourse] = useState(false)
  const [workspaceCourse, setWorkspaceCourse] = useState<Course | null>(null)
  const [studentCourse, setStudentCourse] = useState<Course | null>(null)
  const [studentPage, setStudentPage] = useState<'CATALOG' | 'PROGRESS'>('CATALOG')
  const [adminPage, setAdminPage] = useState<'COURSES' | 'USERS'>('COURSES')
  const [notice, setNotice] = useState<string | null>(null)
  const [authError, setAuthError] = useState<string | null>(null)
  const [invitationToken, setInvitationToken] = useState<string | null>(invitationTokenFromLocation)
  const [invitationMessage, setInvitationMessage] = useState<string | null>(null)
  const [acceptingInvitation, setAcceptingInvitation] = useState(false)

  useEffect(() => {
    const updateInvitation = () => {
      setInvitationToken(invitationTokenFromLocation())
      setInvitationMessage(null)
    }
    window.addEventListener('hashchange', updateInvitation)
    return () => window.removeEventListener('hashchange', updateInvitation)
  }, [])

  useEffect(() => {
    const unsubscribe = session.subscribeToExpiry(() => {
      resetDashboard()
      openLogin()
      setAuthError('Сессия истекла. Войдите снова, чтобы продолжить.')
    })
    const saved = session.token
    const controller = new AbortController()
    if (saved) {
      void request<User>('/auth/me', saved, { signal: controller.signal, cache: 'no-store' })
        .then((profile) => {
          if (!controller.signal.aborted && session.token === saved) {
            setCourses([])
            setUser(profile)
          }
        })
        .catch(() => {
          if (!controller.signal.aborted && session.token === saved) {
            setNotice('Не удалось проверить сессию. Проверьте подключение и обновите страницу.')
          }
        })
        .finally(() => { if (!controller.signal.aborted) setRestoring(false) })
    }
    return () => { controller.abort(); unsubscribe() }
  }, [])

  useEffect(() => {
    if (token && user) void loadDashboard(token, user)
  }, [token, user])

  const totals = useMemo(() => ({
    courses: courses.length,
    published: courses.filter((course) => course.status === 'PUBLISHED').length,
    lessons: Object.values(metrics).reduce((sum, item) => sum + item.lessons, 0),
  }), [courses, metrics])

  async function loadDashboard(activeToken: string, activeUser: User) {
    setLoading(true)
    try {
      const allCourses = await request<Course[]>('/courses', activeToken)
      if (session.token !== activeToken) return
      const visibleCourses = activeUser.role === 'STUDENT'
        ? allCourses
        : allCourses.filter((course) => course.authorId === activeUser.id)
      setCourses(visibleCourses)

      if (activeUser.role === 'STUDENT') {
        setMetrics({})
        return
      }

      const metricPairs = await Promise.all(
        visibleCourses.map(async (course) => {
          const lessons = await request<Array<unknown>>(`/courses/${course.id}/lessons`, activeToken).catch(() => [])
          if (session.token !== activeToken) return
          const progress = await request<Array<{ progressPercentage: number }>>(
            `/teacher/courses/${course.id}/students`,
            activeToken,
          ).catch(() => [])
          const averageProgress = progress.length
            ? Math.round(progress.reduce((sum, item) => sum + item.progressPercentage, 0) / progress.length)
            : null
          return [course.id, { lessons: lessons.length, students: progress.length, averageProgress }] as const
        }),
      )
      if (session.token === activeToken) setMetrics(Object.fromEntries(metricPairs.filter(pair => pair !== undefined)))
    } catch (error) {
      if (session.token === activeToken) setNotice(error instanceof Error ? error.message : 'Не удалось загрузить курсы')
    } finally {
      if (session.token === activeToken) setLoading(false)
    }
  }

  async function handleLogin(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const email = String(form.get('email') ?? '')
    const password = String(form.get('password') ?? '')
    setLoading(true)
    setAuthError(null)
    try {
      await startSession(email, password)
      setShowLogin(false)
      setNotice(null)
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : 'Не удалось войти')
    } finally {
      setLoading(false)
    }
  }

  async function handleRegister(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const fullName = String(form.get('fullName') ?? '').trim()
    const email = String(form.get('email') ?? '').trim()
    const password = String(form.get('password') ?? '')
    const passwordConfirmation = String(form.get('passwordConfirmation') ?? '')
    if (password !== passwordConfirmation) {
      setAuthError('Пароли не совпадают.')
      return
    }

    setLoading(true)
    setAuthError(null)
    try {
      await request('/auth/register', undefined, {
        method: 'POST',
        body: JSON.stringify({ fullName, email, password }),
      })
      await startSession(email, password)
      setShowLogin(false)
      setShowRegister(false)
      setNotice('Аккаунт создан. Добро пожаловать в Кампус!')
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : 'Не удалось создать аккаунт')
    } finally {
      setLoading(false)
    }
  }

  async function startSession(email: string, password: string) {
    const result = await request<{ token: string; email: string; fullName: string; role: User['role'] }>('/auth/login', undefined, {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    })
    const nextUser = await request<User>('/auth/me', result.token)
    session.start(result.token)
    setCourses([])
    setUser(nextUser)
  }

  function logout() {
    session.clear()
    resetDashboard()
  }

  function resetDashboard() {
    setLoading(false)
    setShowCreateCourse(false)
    setNotice(null)
    setUser(null)
    setCourses(demoCourses)
    setMetrics({})
    setWorkspaceCourse(null)
    setStudentCourse(null)
    setStudentPage('CATALOG')
    setAdminPage('COURSES')
  }

  async function acceptInvitation() {
    if (!token || !user || !invitationToken) return
    setAcceptingInvitation(true)
    setInvitationMessage(null)
    try {
      await request<void>('/invitations/accept', token, {
        method: 'POST',
        body: JSON.stringify({ token: invitationToken }),
      })
      window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}`)
      setInvitationToken(null)
      setInvitationMessage('Приглашение принято. Опубликованный курс появится в каталоге.')
      await loadDashboard(token, user)
    } catch (error) {
      setInvitationMessage(error instanceof Error ? error.message : 'Не удалось принять приглашение')
    } finally {
      setAcceptingInvitation(false)
    }
  }

  function showNextStep(message: string) {
    setNotice(message)
  }

  function openCourseCreation() {
    if (!user) {
      setShowLogin(true)
      return
    }
    if (user.role === 'STUDENT') {
      setNotice('Создание курсов доступно преподавателю или администратору.')
      return
    }
    setShowCreateCourse(true)
  }

  function openLogin() {
    setAuthError(null)
    setShowRegister(false)
    setShowLogin(true)
  }

  function openRegister() {
    setAuthError(null)
    setShowRegister(true)
    setShowLogin(true)
  }

  function closeAuthDialog() {
    setShowLogin(false)
    setShowRegister(false)
    setAuthError(null)
  }

  async function handleCreateCourse(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!token || !user) {
      setShowCreateCourse(false)
      setShowLogin(true)
      return
    }

    const form = new FormData(event.currentTarget)
    const coverUrl = String(form.get('coverUrl') ?? '').trim()
    setLoading(true)
    try {
      const course = await request<Course>('/courses', token, {
        method: 'POST',
        body: JSON.stringify({
          title: String(form.get('title') ?? '').trim(),
          description: String(form.get('description') ?? '').trim() || null,
          discipline: String(form.get('discipline') ?? '').trim() || null,
          coverUrl: coverUrl || null,
          visibility: String(form.get('visibility') ?? 'PUBLIC'),
        }),
      })
      setCourses((currentCourses) => [course, ...currentCourses])
      setMetrics((currentMetrics) => ({ ...currentMetrics, [course.id]: { lessons: 0, students: 0, averageProgress: null } }))
      setShowCreateCourse(false)
      setWorkspaceCourse(course)
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось создать курс')
    } finally {
      setLoading(false)
    }
  }

  const canCreate = user?.role === 'TEACHER' || user?.role === 'ADMIN'
  const isStudent = user?.role === 'STUDENT'
  const isAdmin = user?.role === 'ADMIN'

  if (restoring) return <main className="notice" role="status">Проверяем сессию…</main>

  return (
    <main className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="#top" aria-label="Кампус: в начало">
          <span className="brand-mark">K</span>
          <span>Кампус</span>
        </a>
        <nav className="navigation" aria-label="Основная навигация">
          <button className={`nav-item ${(!isStudent && !(isAdmin && adminPage === 'USERS')) || studentPage === 'CATALOG' ? 'active' : ''}`} onClick={() => { if (isStudent) { setStudentCourse(null); setStudentPage('CATALOG') } else { setAdminPage('COURSES'); setWorkspaceCourse(null) } }}><span>▦</span> {isStudent ? 'Каталог курсов' : 'Мои курсы'}</button>
          <button className={`nav-item ${isStudent && studentPage === 'PROGRESS' ? 'active' : ''}`} onClick={() => isStudent ? (setStudentCourse(null), setStudentPage('PROGRESS')) : showNextStep('Раздел аналитики появится после редактора курсов.')}><span>◔</span> {isStudent ? 'Мой прогресс' : 'Аналитика'}</button>
          {isAdmin && <button className={`nav-item ${adminPage === 'USERS' ? 'active' : ''}`} onClick={() => { setAdminPage('USERS'); setWorkspaceCourse(null) }}><span>♙</span> Пользователи</button>}
          <button className="nav-item" onClick={() => showNextStep('Настройки профиля будут добавлены отдельным этапом.')}><span>⚙</span> Настройки</button>
        </nav>
        <div className="sidebar-bottom">
          <div className="help-card"><span>✦</span><p>Нужна помощь с первым курсом?</p><button onClick={() => showNextStep('Подсказки конструктора появятся в следующем этапе.')}>Открыть гайд</button></div>
          {user ? <button className="account" onClick={logout}><span className="avatar">{user.fullName.slice(0, 1).toUpperCase()}</span><span><strong>{user.fullName}</strong><small>Выйти</small></span></button> : <button className="account" onClick={openLogin}><span className="avatar">?</span><span><strong>Демо-режим</strong><small>Войти в аккаунт</small></span></button>}
        </div>
      </aside>

      <section className="content" id="top">
        <header className="topbar">
          <div className="crumb">{isAdmin ? 'Администратор' : isStudent ? 'Студент' : 'Преподаватель'} <span>/</span> {isAdmin && adminPage === 'USERS' ? 'Пользователи' : isStudent ? studentCourse?.title ?? 'Каталог курсов' : workspaceCourse ? workspaceCourse.title : 'Мои курсы'}</div>
          <button className="login-link" onClick={() => user ? logout() : openLogin()}>{user ? 'Выйти' : 'Войти'}</button>
        </header>

        {(invitationToken || invitationMessage) && <section className="invitation-redeem" aria-label="Приглашение на курс">
          {invitationToken && <><h2>Приглашение на курс</h2><p>{user ? `Вы вошли как ${user.email}. Для принятия приглашения нужен аккаунт с указанным преподавателю email.` : 'Войдите или зарегистрируйтесь с email, на который преподаватель оформил приглашение.'}</p>
            <div className="invitation-redeem-actions">{user ? <><button className="primary-button" disabled={acceptingInvitation} onClick={() => void acceptInvitation()}>{acceptingInvitation ? 'Принимаем…' : 'Принять приглашение'}</button><button className="secondary-button" onClick={logout}>Сменить аккаунт</button></> : <><button className="primary-button" onClick={openLogin}>Войти</button><button className="secondary-button" onClick={openRegister}>Зарегистрироваться</button></>}</div></>}
          {invitationMessage && <p role="status">{invitationMessage}</p>}
        </section>}

        {isAdmin && adminPage === 'USERS' ? <AdminUsersPage token={token} currentUserId={user.id} /> : isStudent ? studentCourse ? <StudentCourseViewer
          userId={user.id}
          course={studentCourse}
          token={token}
          onBack={() => { setStudentCourse(null); setStudentPage('CATALOG') }}
        /> : studentPage === 'PROGRESS' ? <StudentProgressDashboard
          courses={courses}
          token={token}
        /> : <StudentCatalog
          courses={courses}
          loading={loading}
          onOpen={(course) => { setStudentCourse(course); setStudentPage('CATALOG') }}
        /> : workspaceCourse ? <CourseWorkspace
          course={workspaceCourse}
          userId={user?.id ?? 0}
          token={token}
          onBack={() => setWorkspaceCourse(null)}
          onCourseUpdated={(nextCourse) => {
            setWorkspaceCourse(nextCourse)
            setCourses((currentCourses) => currentCourses.map((course) => course.id === nextCourse.id ? nextCourse : course))
          }}
        /> : <>
        <div className="page-heading">
          <div><p className="eyebrow">ВАША РАБОЧАЯ ОБЛАСТЬ</p><h1>Мои курсы</h1><p className="subtitle">Создавайте понятные занятия и следите, как студенты осваивают материал.</p></div>
          <button className="primary-button" disabled={!canCreate && Boolean(user)} onClick={openCourseCreation}><span>＋</span> Создать курс</button>
        </div>

        {user && !canCreate && <div className="role-note">У вас роль «студент». Создание курсов доступно преподавателю или администратору.</div>}
        {notice && <div className="notice" role="status">{notice}<button aria-label="Закрыть уведомление" onClick={() => setNotice(null)}>×</button></div>}

        <section className="stats" aria-label="Сводка по курсам">
          <article><span className="stat-icon purple">▦</span><div><strong>{totals.courses}</strong><p>Всего курсов</p></div></article>
          <article><span className="stat-icon green">↗</span><div><strong>{totals.published}</strong><p>Опубликовано</p></div></article>
          <article><span className="stat-icon orange">▤</span><div><strong>{totals.lessons || '—'}</strong><p>Уроков в курсах</p></div></article>
        </section>

        <section id="courses" className="courses-section">
          <div className="section-heading"><h2>Ваши курсы</h2><span>{loading ? 'Загружаем…' : `${courses.length} ${courses.length === 1 ? 'курс' : courses.length < 5 ? 'курса' : 'курсов'}`}</span></div>
          <div className="course-grid">
            {courses.map((course, index) => <CourseCard key={course.id} course={course} metrics={metrics[course.id]} accent={index % 3} onOpen={() => setWorkspaceCourse(course)} />)}
            {canCreate && <button className="new-course-card" onClick={openCourseCreation}><span>＋</span><strong>Новый курс</strong><small>Начните с названия и описания</small></button>}
          </div>
        </section>
        </>}
      </section>

      {showLogin && <div className="modal-backdrop" role="presentation" onMouseDown={closeAuthDialog}><section className="login-dialog" role="dialog" aria-modal="true" aria-labelledby="auth-title" onMouseDown={(event) => event.stopPropagation()}><button className="close-modal" onClick={closeAuthDialog} aria-label="Закрыть">×</button><span className="dialog-icon">K</span>{showRegister ? <><h2 id="auth-title">Создать аккаунт</h2><p>Новый аккаунт получает роль студента. Преподавательские права назначаются отдельно.</p><form onSubmit={handleRegister}><label>ФИО<input name="fullName" placeholder="Иванов Иван Иванович" autoComplete="name" required autoFocus /></label><label>Email<input name="email" type="email" placeholder="student@college.ru" autoComplete="email" required /></label><label>Пароль<input name="password" type="password" placeholder="Минимум 8 символов" autoComplete="new-password" minLength={8} required /></label><label>Повторите пароль<input name="passwordConfirmation" type="password" placeholder="Повторите пароль" autoComplete="new-password" minLength={8} required /></label>{authError && <p className="auth-error" role="alert">{authError}</p>}<button className="primary-button full" disabled={loading}>{loading ? 'Создаём аккаунт…' : 'Зарегистрироваться'}</button></form><p className="auth-switch">Уже есть аккаунт? <button type="button" onClick={openLogin}>Войти</button></p></> : <><h2 id="auth-title">Войти в Кампус</h2><p>Введите данные аккаунта из backend.</p><form onSubmit={handleLogin}><label>Email<input name="email" type="email" placeholder="student@college.ru" autoComplete="email" required autoFocus /></label><label>Пароль<input name="password" type="password" placeholder="Не менее 8 символов" autoComplete="current-password" required /></label>{authError && <p className="auth-error" role="alert">{authError}</p>}<button className="primary-button full" disabled={loading}>{loading ? 'Входим…' : 'Войти и загрузить курсы'}</button></form><p className="auth-switch">Нет аккаунта? <button type="button" onClick={openRegister}>Зарегистрироваться</button></p></>}</section></div>}
      {showCreateCourse && <CreateCourseDialog loading={loading} onClose={() => setShowCreateCourse(false)} onSubmit={handleCreateCourse} />}
    </main>
  )
}

function CreateCourseDialog({ loading, onClose, onSubmit }: { loading: boolean; onClose: () => void; onSubmit: (event: FormEvent<HTMLFormElement>) => void }) {
  return <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
    <section className="create-dialog" role="dialog" aria-modal="true" aria-labelledby="create-course-title" onMouseDown={(event) => event.stopPropagation()}>
      <button className="close-modal" onClick={onClose} aria-label="Закрыть">×</button>
      <div className="wizard-head"><span className="dialog-icon">＋</span><div><p>НОВЫЙ КУРС</p><h2 id="create-course-title">Соберите основу курса</h2></div></div>
      <p className="wizard-intro">Укажите самое важное. Уроки и материалы добавим уже в редакторе.</p>
      <form className="course-form" onSubmit={onSubmit}>
        <label>Название курса<input name="title" placeholder="Например, Основы веб-разработки" maxLength={255} required autoFocus /></label>
        <label>Краткое описание<textarea name="description" placeholder="Чему научатся студенты и для кого этот курс" maxLength={2000} rows={3} /></label>
        <div className="form-row"><label>Дисциплина<input name="discipline" placeholder="Программирование" maxLength={100} /></label><label>Обложка <span className="optional">необязательно</span><input name="coverUrl" type="url" placeholder="https://…" /></label></div>
        <fieldset><legend>Доступ к курсу</legend><label className="choice"><input type="radio" name="visibility" value="PUBLIC" defaultChecked /><span><strong>Публичный</strong><small>Доступен всем пользователям платформы</small></span></label><label className="choice"><input type="radio" name="visibility" value="PRIVATE" /><span><strong>Приватный</strong><small>Доступен только приглашённым студентам</small></span></label></fieldset>
        <div className="form-actions"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button className="primary-button" disabled={loading}>{loading ? 'Создаём…' : 'Создать и открыть редактор'} <span>→</span></button></div>
      </form>
    </section>
  </div>
}

function StudentCatalog({ courses, loading, onOpen }: { courses: Course[]; loading: boolean; onOpen: (course: Course) => void }) {
  return <section className="student-catalog">
    <div className="page-heading">
      <div><p className="eyebrow">ОБУЧЕНИЕ</p><h1>Каталог курсов</h1><p className="subtitle">Выберите курс и проходите опубликованные уроки в удобном темпе.</p></div>
    </div>
    <section id="courses" className="courses-section">
      <div className="section-heading"><h2>Доступные курсы</h2><span>{loading ? 'Загружаем…' : `${courses.length} ${courseWord(courses.length)}`}</span></div>
      {courses.length ? <div className="course-grid">
        {courses.map((course, index) => <StudentCourseCard key={course.id} course={course} accent={index % 3} onOpen={() => onOpen(course)} />)}
      </div> : <div className="student-empty"><span>▦</span><h2>Пока нет доступных курсов</h2><p>Когда преподаватель опубликует курс или пригласит вас в приватный курс, он появится здесь.</p></div>}
    </section>
  </section>
}

function AdminUsersPage({ token, currentUserId }: { token: string | null; currentUserId: number }) {
  const [users, setUsers] = useState<AdminUser[]>([])
  const [loading, setLoading] = useState(true)
  const [updatingUserId, setUpdatingUserId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function loadUsers() {
    if (!token) return
    setLoading(true)
    setError(null)
    try {
      setUsers(await request<AdminUser[]>('/admin/users', token))
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : 'Не удалось загрузить пользователей')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void loadUsers()
  }, [token])

  async function updateUser(userId: number, payload: Partial<Pick<AdminUser, 'role' | 'isActive'>>) {
    if (!token) return
    setUpdatingUserId(userId)
    setError(null)
    try {
      const updated = await request<AdminUser>(`/admin/users/${userId}`, token, {
        method: 'PATCH',
        body: JSON.stringify(payload),
      })
      setUsers((currentUsers) => currentUsers.map((currentUser) => currentUser.id === userId ? updated : currentUser))
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : 'Не удалось сохранить изменения')
    } finally {
      setUpdatingUserId(null)
    }
  }

  return <section className="admin-users-page">
    <div className="page-heading">
      <div><p className="eyebrow">АДМИНИСТРИРОВАНИЕ</p><h1>Пользователи</h1><p className="subtitle">Назначайте роли и управляйте доступом к платформе.</p></div>
      <button className="secondary-button" disabled={loading} onClick={() => void loadUsers()}>Обновить</button>
    </div>
    {error && <div className="notice" role="alert">{error}</div>}
    {loading ? <p className="student-loading">Загружаем пользователей…</p> : <div className="admin-users-table">
      <div className="admin-user-row admin-user-head"><span>Пользователь</span><span>Роль</span><span>Статус</span><span>Регистрация</span></div>
      {users.map((managedUser) => {
        const isCurrentUser = managedUser.id === currentUserId
        const isUpdating = updatingUserId === managedUser.id
        return <div className="admin-user-row" key={managedUser.id}>
          <div><strong>{managedUser.fullName}</strong><small>{managedUser.email}{isCurrentUser ? ' · это вы' : ''}</small></div>
          <select value={managedUser.role} disabled={isUpdating || isCurrentUser} onChange={(event) => void updateUser(managedUser.id, { role: event.target.value as User['role'] })} aria-label={`Роль: ${managedUser.fullName}`}>
            <option value="STUDENT">Студент</option><option value="TEACHER">Преподаватель</option><option value="ADMIN">Администратор</option>
          </select>
          <button className={`user-status ${managedUser.isActive ? 'active' : 'inactive'}`} disabled={isUpdating || isCurrentUser} onClick={() => void updateUser(managedUser.id, { isActive: !managedUser.isActive })}>{managedUser.isActive ? 'Активен' : 'Отключён'}</button>
          <span>{formatDate(managedUser.createdAt)}</span>
        </div>
      })}
    </div>}
  </section>
}

function StudentProgressDashboard({ courses, token }: { courses: Course[]; token: string | null }) {
  const [progress, setProgress] = useState<CourseProgress[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!token) return
    let active = true
    setLoading(true)
    setError(null)
    void Promise.all([
      request<MyProgressResponse>('/me/progress', token),
      ...courses.map((course) => request<Lesson[]>(`/courses/${course.id}/lessons`, token)),
    ]).then(([myProgress, ...courseLessons]) => {
      if (!active) return
      const completedLessonIds = new Set(myProgress.completedLessonIds)
      setProgress(courses.map((course, index) => {
        const totalLessons = courseLessons[index].length
        const completedLessons = courseLessons[index].filter((lesson) => completedLessonIds.has(lesson.id)).length
        return { course, completedLessons, totalLessons, percentage: totalLessons ? Math.round(completedLessons * 100 / totalLessons) : 0 }
      }))
    }).catch((requestError) => {
      if (active) setError(requestError instanceof Error ? requestError.message : 'Не удалось загрузить прогресс')
    }).finally(() => {
      if (active) setLoading(false)
    })
    return () => { active = false }
  }, [courses, token])

  return <section className="student-progress-page"><div className="page-heading"><div><p className="eyebrow">ВАШЕ ОБУЧЕНИЕ</p><h1>Мой прогресс</h1><p className="subtitle">Следите за пройденными уроками и возвращайтесь к курсам в удобном темпе.</p></div></div>{loading ? <p className="student-loading">Загружаем прогресс…</p> : error ? <div className="notice">{error}</div> : progress.length ? <div className="my-progress-list">{progress.map((item) => <article className="my-progress-card" key={item.course.id}><div><p>{item.course.discipline || 'Курс'} · {item.course.authorName}</p><h2>{item.course.title}</h2><small>{item.completedLessons} из {item.totalLessons} {lessonWord(item.totalLessons)} завершено</small></div><div className="my-progress-value"><strong>{item.percentage}%</strong><div><i style={{ width: `${item.percentage}%` }} /></div></div></article>)}</div> : <div className="student-empty"><span>◔</span><h2>Пока нет курсов</h2><p>Откройте доступный курс, чтобы начать обучение.</p></div>}</section>
}

function StudentCourseCard({ course, accent, onOpen }: { course: Course; accent: number; onOpen: () => void }) {
  return <article className="course-card student-course-card">
    <div className={`course-cover accent-${accent}`} style={course.coverUrl ? { backgroundImage: `linear-gradient(120deg, rgba(17,27,52,.28), rgba(17,27,52,.66)), url(${course.coverUrl})` } : undefined}>
      <span className="status published">Доступен</span>
      {!course.coverUrl && <span className="cover-glyph">◈</span>}
    </div>
    <div className="course-body">
      <p className="discipline">{course.discipline || 'Без дисциплины'} <span>•</span> {course.authorName}</p>
      <h3>{course.title}</h3>
      <p className="description">{course.description || 'Описание курса пока не добавлено.'}</p>
      <div className="course-footer"><small>Опубликованный курс</small><button onClick={onOpen}>Открыть курс <span>→</span></button></div>
    </div>
  </article>
}

function StudentCourseViewer({ userId, course, token, onBack, readOnly = false }: { userId: number; course: Course; token: string | null; onBack: () => void; readOnly?: boolean }) {
  const [lessons, setLessons] = useState<Lesson[]>([])
  const [tasks, setTasks] = useState<LearningTask[]>([])
  const [tasksLoading, setTasksLoading] = useState(false)
  const [tasksError, setTasksError] = useState<string | null>(null)
  const [taskReload, setTaskReload] = useState(0)
  const [completedLessonIds, setCompletedLessonIds] = useState<number[]>([])
  const [completingLesson, setCompletingLesson] = useState(false)
  const [progressError, setProgressError] = useState<string | null>(null)
  const [selectedLessonId, setSelectedLessonId] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!token) return
    let active = true
    void request<Lesson[]>(`/courses/${course.id}/lessons`, token)
      .then((nextLessons) => {
        if (!active) return
        setLessons(nextLessons)
        setSelectedLessonId(nextLessons[0]?.id ?? null)
      })
      .catch((requestError) => {
        if (active) setError(requestError instanceof Error ? requestError.message : 'Не удалось загрузить уроки')
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => { active = false }
  }, [course.id, token])

  useEffect(() => {
    if (!token) return
    let active = true
    void request<MyProgressResponse>('/me/progress', token)
      .then((progress) => {
        if (active) setCompletedLessonIds(progress.completedLessonIds)
      })
      .catch(() => {
        if (active) setCompletedLessonIds([])
      })
    return () => { active = false }
  }, [token])

  const selectedLesson = lessons.find((lesson) => lesson.id === selectedLessonId) ?? null

  async function completeSelectedLesson() {
    if (!token || !selectedLesson || completedLessonIds.includes(selectedLesson.id)) return
    setCompletingLesson(true)
    setProgressError(null)
    try {
      await request<void>(`/lessons/${selectedLesson.id}/complete`, token, { method: 'POST' })
      setCompletedLessonIds((current) => [...new Set([...current, selectedLesson.id])])
    } catch (requestError) {
      setProgressError(requestError instanceof Error ? requestError.message : 'Не удалось завершить урок')
    } finally {
      setCompletingLesson(false)
    }
  }

  useEffect(() => {
    if (!token || !selectedLessonId) {
      setTasks([])
      return
    }
    let active = true
    setTasks([])
    setTasksLoading(true)
    setTasksError(null)
    setProgressError(null)
    void request<LearningTask[]>(`/lessons/${selectedLessonId}/tasks`, token)
      .then((nextTasks) => {
        if (active) setTasks(nextTasks)
      })
      .catch((requestError) => {
        if (active) setTasksError(requestError instanceof Error ? requestError.message : 'Не удалось загрузить задания')
      })
      .finally(() => { if (active) setTasksLoading(false) })
    return () => { active = false }
  }, [selectedLessonId, token, taskReload])

  return <section className="student-course-viewer">
    <button className="back-link" onClick={onBack}>{readOnly ? '← К редактированию курса' : '← К каталогу курсов'}</button>
    <div className="student-course-hero">
      <div><p className="eyebrow">{course.discipline || 'КУРС'} · {course.authorName}</p><h1>{course.title}</h1><p>{course.description || 'Описание курса пока не добавлено.'}</p></div>
      <div className="student-course-count"><strong>{lessons.length}</strong><span>{lessonWord(lessons.length)}</span></div>
    </div>
    {loading ? <p className="student-loading">Загружаем уроки…</p> : error ? <div className="notice">{error}</div> : lessons.length ? <div className="student-learning-layout">
      <aside className="student-lesson-nav"><p>СОДЕРЖАНИЕ КУРСА</p>{lessons.map((lesson) => <button key={lesson.id} className={lesson.id === selectedLessonId ? 'selected' : ''} onClick={() => setSelectedLessonId(lesson.id)}><span>{lesson.orderIndex}</span><strong>{lesson.title}</strong></button>)}</aside>
      {selectedLesson && <article className="student-lesson">
        <p className="eyebrow">УРОК {selectedLesson.orderIndex}{completedLessonIds.includes(selectedLesson.id) ? ' · ЗАВЕРШЁН' : ''}</p><h2>{selectedLesson.title}</h2>
        {selectedLesson.description && <p className="student-lesson-description">{selectedLesson.description}</p>}
        {tasksLoading && <p role="status">Загружаем задания…</p>}
        {tasksError && <div className="notice" role="alert">{tasksError}<button onClick={() => setTaskReload((value) => value + 1)}>Повторить</button></div>}
        <div className="student-blocks">{selectedLesson.blocks.map((block) => <StudentBlock userId={userId} key={block.id} block={block} task={tasks.find((task) => task.lessonBlockId === block.id)} token={token} readOnly={readOnly} />)}</div>
        {!readOnly && <div className="lesson-completion"><div><strong>{completedLessonIds.includes(selectedLesson.id) ? 'Урок завершён' : 'Завершить урок'}</strong><p>{completedLessonIds.includes(selectedLesson.id) ? 'Прогресс сохранён в вашем аккаунте.' : 'После выполнения заданий отметьте урок как завершённый.'}</p></div><button className="primary-button" disabled={completingLesson || tasksLoading || Boolean(tasksError) || completedLessonIds.includes(selectedLesson.id)} onClick={() => void completeSelectedLesson()}>{completedLessonIds.includes(selectedLesson.id) ? '✓ Завершено' : completingLesson ? 'Сохраняем…' : 'Завершить урок'}</button>{progressError && <p className="asset-error">{progressError}</p>}</div>}
      </article>}
    </div> : <div className="student-empty"><span>▤</span><h2>В курсе пока нет уроков</h2><p>Вернитесь позже: преподаватель ещё наполняет курс материалами.</p></div>}
  </section>
}

function StudentBlock({ userId, block, task, token, readOnly }: { userId: number; block: LessonBlock; task?: LearningTask; token: string | null; readOnly: boolean }) {
  const text = contentValue(block.content, 'text')
  const title = contentValue(block.content, 'title')
  const url = contentValue(block.content, 'url')

  if (block.blockType === 'TEXT') return <section className="student-block prose-block"><LessonText text={text} formatted={contentValue(block.content, "format") === "MARKDOWN"} /></section>
  if (block.blockType === 'CODE') return <CodeExample code={contentValue(block.content, "code")} language={contentValue(block.content, "language")} />
  if (task?.taskType === 'METHOD' && task.practice && token) {
    return <PracticePanel key={task.id} userId={userId} taskId={task.id} question={task.conditionText}
      practice={task.practice} preview={readOnly} token={token} request={request} />
  }
  if (block.content.taskType === 'METHOD') return <p>Практика пока недоступна.</p>
  if (block.blockType === 'TEST') return <StudentTask block={block} task={task} token={token} readOnly={readOnly} />
  if (block.blockType === 'IMAGE') return <StudentImage url={url} alt={contentValue(block.content, 'alt')} token={token} />
  if (block.blockType === 'VIDEO') return <StudentVideo url={url} title={title} token={token} />
  if (block.blockType === 'FILE') return <StudentFile url={url} title={title} description={contentValue(block.content, 'description')} token={token} />
  if (block.blockType === 'LINK') return <section className="student-block resource-block"><span>↗</span><div><small>ВНЕШНИЙ МАТЕРИАЛ</small><h3>{title}</h3>{contentValue(block.content, 'description') && <p>{contentValue(block.content, 'description')}</p>}<a href={url} target="_blank" rel="noreferrer">Перейти к материалу →</a></div></section>
  return <section className={`student-block callout-block ${contentValue(block.content, 'variant').toLowerCase() || 'info'}`}><span>!</span><div><h3>{title}</h3><p>{text}</p></div></section>
}

function StudentTask({ block, task, token, readOnly }: { block: LessonBlock; task?: LearningTask; token: string | null; readOnly: boolean }) {
  const [answer, setAnswer] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [result, setResult] = useState<'CORRECT' | 'INCORRECT' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const question = task?.conditionText || contentValue(block.content, 'question')
  const options = task?.options || contentList(block.content, 'options')
  const isChoice = task?.taskType === 'SINGLE_CHOICE_TEST'

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!task || !token || !answer) return
    setSubmitting(true)
    setError(null)
    try {
      const response = await request<TaskAttemptResponse>(`/tasks/${task.id}/attempts`, token, {
        method: 'POST',
        body: JSON.stringify({ studentAnswer: answer }),
      })
      setResult(response.status)
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : 'Не удалось отправить ответ')
    } finally {
      setSubmitting(false)
    }
  }

  return <section className="student-block test-block"><span className="student-block-label">ПРОВЕРЬТЕ СЕБЯ</span><h3>{question}</h3>{task && !readOnly ? <form className="student-task-form" onSubmit={submit}>{isChoice ? <div className="test-options">{options.map((option, index) => <label key={`${option}-${index}`}><input type="radio" name={`task-${task.id}`} value={option} checked={answer === option} onChange={() => { setAnswer(option); setResult(null) }} /><span />{option}</label>)}</div> : <label className="short-answer">Ваш ответ<input value={answer} onChange={(event) => { setAnswer(event.target.value); setResult(null) }} placeholder="Введите краткий ответ" /></label>}<button className="secondary-button" disabled={submitting || !answer}>{submitting ? 'Проверяем…' : 'Проверить ответ'}</button>{result && <p className={`task-result ${result.toLowerCase()}`}>{result === 'CORRECT' ? 'Верно! Ответ сохранён.' : 'Пока неверно — попробуйте ещё раз.'}</p>}{error && <p className="asset-error">{error}</p>}</form> : <><div className="test-options">{options.map((option, index) => <div key={`${option}-${index}`}><span />{option}</div>)}</div><small>{readOnly ? 'Режим предпросмотра: ответы студентов здесь не отправляются.' : 'Для этого старого блока ещё не настроена проверка ответа.'}</small></>}</section>
}

function useAssetUrl(url: string, token: string | null) {
  const [assetUrl, setAssetUrl] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!url) {
      setAssetUrl('')
      setError(null)
      return
    }
    if (!isProtectedResource(url)) {
      setAssetUrl(resourceUrl(url))
      setError(null)
      return
    }
    if (!token) {
      setAssetUrl('')
      setError('Войдите в аккаунт, чтобы открыть этот материал.')
      return
    }

    let objectUrl = ''
    let active = true
    setAssetUrl('')
    setError(null)
    void session.fetch(resourceUrl(inlineResourceUrl(url)), token)
      .then(async (response) => {
        if (!response.ok) throw new Error('Не удалось загрузить материал')
        return response.blob()
      })
      .then((blob) => {
        if (!active) return
        objectUrl = URL.createObjectURL(blob)
        setAssetUrl(objectUrl)
      })
      .catch((requestError) => {
        if (active) setError(requestError instanceof Error ? requestError.message : 'Не удалось загрузить материал')
      })
    return () => {
      active = false
      if (objectUrl) URL.revokeObjectURL(objectUrl)
    }
  }, [url, token])

  return { assetUrl, error }
}

function StudentImage({ url, alt, token }: { url: string; alt: string; token: string | null }) {
  const { assetUrl, error } = useAssetUrl(url, token)
  return <figure className="student-block media-block">{assetUrl ? <img src={assetUrl} alt={alt || 'Изображение урока'} /> : <p className="asset-error">{error || 'Изображение не указано.'}</p>}<figcaption>{alt}</figcaption></figure>
}

function StudentVideo({ url, title, token }: { url: string; title: string; token: string | null }) {
  const embedUrl = videoEmbedUrl(url)
  const { assetUrl, error } = useAssetUrl(embedUrl ? '' : url, token)
  const openUrl = embedUrl || assetUrl
  return <section className="student-block media-block">{embedUrl ? <iframe src={embedUrl} title={title || 'Видео урока'} allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture" allowFullScreen /> : assetUrl ? <video controls src={assetUrl}>Ваш браузер не поддерживает видео.</video> : <p className="asset-error">{error || 'Видео не указано.'}</p>}{title && <h3>{title}</h3>}{openUrl && <a href={openUrl} target="_blank" rel="noreferrer">Открыть видео в новой вкладке</a>}</section>
}

function StudentFile({ url, title, description, token }: { url: string; title: string; description: string; token: string | null }) {
  const { assetUrl, error } = useAssetUrl(url, token)
  return <section className="student-block resource-block"><span>↧</span><div><small>ФАЙЛ</small><h3>{title || 'Материал для скачивания'}</h3>{description && <p>{description}</p>}{assetUrl ? <a href={assetUrl} download={title || undefined}>Скачать файл →</a> : <p className="asset-error">{error || 'Файл не указан.'}</p>}</div></section>
}

function videoEmbedUrl(url: string): string | null {
  try {
    const parsedUrl = new URL(url)
    if (parsedUrl.hostname === 'youtu.be') return `https://www.youtube.com/embed/${parsedUrl.pathname.slice(1)}`
    if (parsedUrl.hostname.endsWith('youtube.com')) {
      const videoId = parsedUrl.searchParams.get('v')
      return videoId ? `https://www.youtube.com/embed/${videoId}` : null
    }
  } catch {
    return null
  }
  return null
}

function contentList(content: Record<string, unknown>, key: string): string[] {
  const value = content[key]
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === 'string') : []
}

function courseWord(count: number): string {
  return count % 10 === 1 && count % 100 !== 11 ? 'курс' : count % 10 >= 2 && count % 10 <= 4 && (count % 100 < 10 || count % 100 >= 20) ? 'курса' : 'курсов'
}

function lessonWord(count: number): string {
  return count % 10 === 1 && count % 100 !== 11 ? 'урок' : count % 10 >= 2 && count % 10 <= 4 && (count % 100 < 10 || count % 100 >= 20) ? 'урока' : 'уроков'
}

function CourseWorkspace({ course, userId, token, onBack, onCourseUpdated }: { course: Course; userId: number; token: string | null; onBack: () => void; onCourseUpdated: (course: Course) => void }) {
  const [lessons, setLessons] = useState<Lesson[]>([])
  const [activeSection, setActiveSection] = useState<'LESSONS' | 'STUDENTS' | 'INVITATIONS'>('LESSONS')
  const [students, setStudents] = useState<StudentProgress[]>([])
  const [studentsLoading, setStudentsLoading] = useState(false)
  const [studentsError, setStudentsError] = useState<string | null>(null)
  const [invitations, setInvitations] = useState<CourseInvitation[]>([])
  const [invitationsLoading, setInvitationsLoading] = useState(false)
  const [invitationsError, setInvitationsError] = useState<string | null>(null)
  const [selectedLessonId, setSelectedLessonId] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [showLessonDialog, setShowLessonDialog] = useState(false)
  const [lessonToEdit, setLessonToEdit] = useState<Lesson | null>(null)
  const [showCourseDialog, setShowCourseDialog] = useState(false)
  const [showBlockDialog, setShowBlockDialog] = useState(false)
  const [blockToEdit, setBlockToEdit] = useState<LessonBlock | null>(null)
  const [previewing, setPreviewing] = useState(false)
  const [taskToEdit, setTaskToEdit] = useState<TaskEditor | null>(null)
  const draftPrefix = `education-editor:${userId}:course:${course.id}`

  async function editBlock(block: LessonBlock) {
    if (!token) return
    setSaving(true)
    try {
      const task = block.blockType === 'TEST'
        ? await request<TaskEditor | null>(`/lessons/blocks/${block.id}/task-editor`, token, { cache: 'no-store' })
        : null
      setTaskToEdit(task ?? null)
      setBlockToEdit(block)
      setShowBlockDialog(true)
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось открыть задание')
    } finally { setSaving(false) }
  }

  const selectedLesson = lessons.find((lesson) => lesson.id === selectedLessonId) ?? null

  useEffect(() => {
    if (!token) return
    void loadLessons()
  }, [course.id, token])

  async function loadLessons(preferredId?: number) {
    if (!token) return
    setLoading(true)
    try {
      const nextLessons = await request<Lesson[]>(`/courses/${course.id}/lessons`, token)
      setLessons(nextLessons)
      setSelectedLessonId((currentId) => {
        const candidate = preferredId ?? currentId
        return nextLessons.some((lesson) => lesson.id === candidate) ? candidate : nextLessons[0]?.id ?? null
      })
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось загрузить уроки')
    } finally {
      setLoading(false)
    }
  }

  async function openStudents() {
    if (!token) return
    setActiveSection('STUDENTS')
    setStudentsLoading(true)
    setStudentsError(null)
    try {
      const nextStudents = await request<StudentProgress[]>(`/teacher/courses/${course.id}/students`, token)
      setStudents(nextStudents.sort((first, second) => second.progressPercentage - first.progressPercentage || first.fullName.localeCompare(second.fullName, 'ru')))
    } catch (error) {
      setStudentsError(error instanceof Error ? error.message : 'Не удалось загрузить прогресс студентов')
    } finally {
      setStudentsLoading(false)
    }
  }

  async function openInvitations() {
    if (!token || course.visibility !== 'PRIVATE') return
    setActiveSection('INVITATIONS')
    setInvitationsLoading(true)
    setInvitationsError(null)
    try {
      const nextInvitations = await request<CourseInvitation[]>(`/courses/${course.id}/invitations`, token)
      setInvitations(nextInvitations.sort((first, second) => new Date(second.createdAt).getTime() - new Date(first.createdAt).getTime()))
    } catch (error) {
      setInvitationsError(error instanceof Error ? error.message : 'Не удалось загрузить приглашения')
    } finally {
      setInvitationsLoading(false)
    }
  }

  async function createInvitation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!token) return
    const formElement = event.currentTarget
    const form = new FormData(formElement)
    setSaving(true)
    setInvitationsError(null)
    try {
      const invitation = await request<CourseInvitation>(`/courses/${course.id}/invitations`, token, {
        method: 'POST',
        body: JSON.stringify({ email: String(form.get('email') ?? '').trim() }),
      })
      setInvitations((currentInvitations) => [invitation, ...currentInvitations])
      formElement.reset()
      setNotice('Приглашение создано. Оно будет доступно для принятия в течение семи дней.')
    } catch (error) {
      setInvitationsError(error instanceof Error ? error.message : 'Не удалось создать приглашение')
    } finally {
      setSaving(false)
    }
  }

  async function saveLesson(event: FormEvent<HTMLFormElement>): Promise<boolean> {
    event.preventDefault()
    if (!token) return false
    const form = new FormData(event.currentTarget)
    const orderIndex = Number(form.get('orderIndex'))
    const body = {
      title: String(form.get('title') ?? '').trim(),
      description: String(form.get('description') ?? '').trim() || null,
      orderIndex,
      ...(lessonToEdit ? { isPublished: form.get('isPublished') === 'on' } : {}),
    }
    setSaving(true)
    try {
      const lesson = lessonToEdit
        ? await request<Lesson>(`/lessons/${lessonToEdit.id}`, token, { method: 'PUT', body: JSON.stringify(body) })
        : await request<Lesson>(`/courses/${course.id}/lessons`, token, { method: 'POST', body: JSON.stringify(body) })
      await loadLessons(lesson.id)
      setShowLessonDialog(false)
      setNotice(lessonToEdit ? 'Урок сохранён.' : 'Урок добавлен в курс.')
      return true
    } finally {
      setSaving(false)
    }
  }

  async function deleteLesson() {
    if (!token || !selectedLesson || !window.confirm(`Удалить урок «${selectedLesson.title}»?`)) return
    setSaving(true)
    try {
      await request<void>(`/lessons/${selectedLesson.id}`, token, { method: 'DELETE' })
      await loadLessons()
      setNotice('Урок удалён.')
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось удалить урок')
    } finally {
      setSaving(false)
    }
  }

  async function saveBlock(event: FormEvent<HTMLFormElement>): Promise<boolean> {
    event.preventDefault()
    if (!token || !selectedLesson) return false
    const form = new FormData(event.currentTarget)
    const blockType = String(form.get('blockType')) as BlockType
    const orderIndex = Number(form.get('orderIndex'))
    let content = blockContentFromForm(blockType, form)
    const taskPayload = blockType !== 'TEST' || taskToEdit?.hasAttempts ? null : form.get('taskType') === 'METHOD' ? {
      taskType: 'METHOD', conditionText: String(form.get('question') ?? '').trim(), practice: readPractice(form),
    } : {
      taskType: String(form.get('taskType') ?? 'SINGLE_CHOICE_TEST') as TaskType,
      conditionText: String(form.get('question') ?? '').trim(),
      correctAnswer: String(form.get('correctAnswer') ?? '').trim(),
      options: String(form.get('options') ?? '').split('\n').map((option) => option.trim()).filter(Boolean),
    }
    const mediaFile = form.get('mediaFile')
    setSaving(true)
    try {
      if (mediaFile instanceof File && mediaFile.size > 50 * 1024 * 1024) {
        throw new Error('Размер файла превышает 50 МБ.')
      }
      if (mediaFile instanceof File && mediaFile.size > 0) {
        const uploadedFile = await uploadCourseFile(mediaFile, course.id, token)
        content = {
          ...content,
          url: uploadedFile.downloadUrl,
          title: contentValue(content, 'title') || uploadedFile.originalFilename,
          mimeType: uploadedFile.mimeType,
          sizeBytes: uploadedFile.sizeBytes,
        }
      }
      if (['IMAGE', 'VIDEO', 'FILE'].includes(blockType) && !contentValue(content, 'url')) {
        throw new Error('Выберите файл на устройстве или укажите ссылку.')
      }
      await (blockToEdit
        ? request<LessonBlock>(`/lessons/blocks/${blockToEdit.id}`, token, {
          method: 'PUT',
          body: JSON.stringify({ blockType, content, orderIndex, task: taskPayload }),
        })
        : request<LessonBlock>(`/lessons/${selectedLesson.id}/blocks`, token, {
          method: 'POST',
          body: JSON.stringify({ blockType, content, orderIndex, task: taskPayload }),
        }))
      await loadLessons()
      setShowBlockDialog(false)
      setBlockToEdit(null)
      setNotice(blockToEdit ? 'Блок сохранён.' : 'Блок добавлен в урок.')
      return true
    } finally {
      setSaving(false)
    }
  }

  async function deleteBlock(block: LessonBlock) {
    if (!token || !selectedLesson || !window.confirm('Удалить этот блок?')) return
    setSaving(true)
    try {
      await request<void>(`/lessons/blocks/${block.id}`, token, { method: 'DELETE' })
      await loadLessons()
      setNotice('Блок удалён.')
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось удалить блок')
    } finally {
      setSaving(false)
    }
  }

  async function moveBlock(block: LessonBlock, direction: -1 | 1) {
    if (!token || !selectedLesson) return
    const sortedBlocks = [...selectedLesson.blocks].sort((a, b) => a.orderIndex - b.orderIndex)
    const currentIndex = sortedBlocks.findIndex((currentBlock) => currentBlock.id === block.id)
    const targetBlock = sortedBlocks[currentIndex + direction]
    if (!targetBlock) return
    setSaving(true)
    try {
      await request<LessonBlock>(`/lessons/blocks/${block.id}`, token, {
        method: 'PUT',
        body: JSON.stringify({ blockType: block.blockType, content: block.content, orderIndex: targetBlock.orderIndex }),
      })
      await loadLessons()
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось изменить порядок блоков')
    } finally {
      setSaving(false)
    }
  }

  async function saveCourse(event: FormEvent<HTMLFormElement>): Promise<boolean> {
    event.preventDefault()
    if (!token) return false
    const form = new FormData(event.currentTarget)
    setSaving(true)
    try {
      const nextCourse = await request<Course>(`/courses/${course.id}`, token, {
        method: 'PATCH',
        body: JSON.stringify({
          title: String(form.get('title') ?? '').trim(),
          description: String(form.get('description') ?? '').trim() || null,
          discipline: String(form.get('discipline') ?? '').trim() || null,
          coverUrl: String(form.get('coverUrl') ?? '').trim() || null,
          visibility: String(form.get('visibility') ?? 'PUBLIC'),
        }),
      })
      onCourseUpdated(nextCourse)
      setShowCourseDialog(false)
      setNotice('Настройки курса сохранены.')
      return true
    } finally {
      setSaving(false)
    }
  }

  async function publishCourse() {
    if (!token || course.status !== 'DRAFT') return
    setSaving(true)
    try {
      const nextCourse = await request<Course>(`/courses/${course.id}/publish`, token, { method: 'POST' })
      onCourseUpdated(nextCourse)
      setNotice('Курс опубликован и доступен студентам в соответствии с настройками доступа.')
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось опубликовать курс')
    } finally {
      setSaving(false)
    }
  }

  async function archiveCourse() {
    if (!token || course.status === 'ARCHIVED' || !window.confirm(`Архивировать курс «${course.title}»? Студенты сохранят историю прохождения, но курс больше не будет доступен для нового прохождения.`)) return
    setSaving(true)
    try {
      const nextCourse = await request<Course>(`/courses/${course.id}/archive`, token, { method: 'POST' })
      onCourseUpdated(nextCourse)
      setNotice('Курс перемещён в архив. История обучения сохранена.')
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Не удалось архивировать курс')
    } finally {
      setSaving(false)
    }
  }

  if (previewing) return <StudentCourseViewer userId={userId} course={course} token={token} onBack={() => setPreviewing(false)} readOnly />

  return <section className="workspace">
    <button className="back-link" onClick={onBack}>← Все курсы</button>
    <div className="workspace-hero"><div><p className="eyebrow">{statusLabel(course.status)} · {course.visibility === 'PUBLIC' ? 'Публичный курс' : 'Приватный курс'}</p><h1>{course.title}</h1><p>{course.description || 'Описание можно дополнить в настройках курса.'}</p></div><div className="workspace-actions"><button className="secondary-button" onClick={() => setPreviewing(true)}>Предпросмотр</button><button className="secondary-button" onClick={() => setShowCourseDialog(true)}>Настройки курса</button>{course.status !== 'ARCHIVED' && <button className="danger-button" disabled={saving} onClick={() => void archiveCourse()}>Архивировать</button>}<button className="primary-button" disabled={saving || course.status !== 'DRAFT'} onClick={() => void publishCourse()}>{course.status === 'PUBLISHED' ? 'Опубликован' : course.status === 'ARCHIVED' ? 'В архиве' : 'Опубликовать курс'}</button></div></div>
    {notice && <div className="notice workspace-notice" role="status">{notice}<button aria-label="Закрыть уведомление" onClick={() => setNotice(null)}>×</button></div>}
    <div className="workspace-grid"><aside><p>СОДЕРЖАНИЕ КУРСА</p><button className={`outline-item ${activeSection === 'LESSONS' ? 'active' : ''}`} onClick={() => setActiveSection('LESSONS')}>▤ Уроки <span>{lessons.length}</span></button><button className={`outline-item ${activeSection === 'STUDENTS' ? 'active' : ''}`} onClick={() => void openStudents()}>◔ Студенты <span>{students.length || '—'}</span></button>{course.visibility === 'PRIVATE' && <button className={`outline-item ${activeSection === 'INVITATIONS' ? 'active' : ''}`} onClick={() => void openInvitations()}>✉ Приглашения <span>{invitations.length || '—'}</span></button>}<button className="outline-item" onClick={() => setShowCourseDialog(true)}>◎ О курсе</button>{activeSection === 'LESSONS' && <button className="add-lesson-link" onClick={() => { setLessonToEdit(null); setShowLessonDialog(true) }}>＋ Добавить урок</button>}</aside>
      <article className="lesson-editor">
        {activeSection === 'STUDENTS' ? <TeacherProgressPanel students={students} loading={studentsLoading} error={studentsError} onRetry={() => void openStudents()} /> : activeSection === 'INVITATIONS' ? <InvitationPanel invitations={invitations} loading={invitationsLoading} saving={saving} error={invitationsError} onRetry={() => void openInvitations()} onSubmit={createInvitation} /> : loading ? <p className="editor-placeholder">Загружаем уроки…</p> : selectedLesson ? <>
          <div className="lesson-editor-head"><div><p className="eyebrow">УРОК {selectedLesson.orderIndex} · {selectedLesson.isPublished ? 'ОПУБЛИКОВАН' : 'ЧЕРНОВИК'}</p><h2>{selectedLesson.title}</h2></div><div className="lesson-actions"><button className="secondary-button" onClick={() => { setLessonToEdit(selectedLesson); setShowLessonDialog(true) }}>Редактировать</button><button className="danger-button" disabled={saving} onClick={() => void deleteLesson()}>Удалить</button></div></div>
          <p className="lesson-description">{selectedLesson.description || 'У этого урока пока нет описания.'}</p>
          <section className="blocks-editor"><div className="blocks-heading"><div><p className="eyebrow">СОДЕРЖИМОЕ УРОКА</p><h3>{selectedLesson.blocks.length ? `${selectedLesson.blocks.length} ${blockWord(selectedLesson.blocks.length)}` : 'Пока нет материалов'}</h3></div><button className="primary-button" onClick={() => { setBlockToEdit(null); setTaskToEdit(null); setShowBlockDialog(true) }}><span>＋</span> Добавить блок</button></div>{selectedLesson.blocks.length ? <div className="blocks-list">{[...selectedLesson.blocks].sort((a, b) => a.orderIndex - b.orderIndex).map((block, index) => <LessonBlockCard key={block.id} block={block} isFirst={index === 0} isLast={index === selectedLesson.blocks.length - 1} disabled={saving} onMove={moveBlock} onEdit={() => void editBlock(block)} onDelete={() => void deleteBlock(block)} />)}</div> : <div className="blocks-empty"><span>＋</span><p>Соберите урок из текстов, кода, тестов, медиа и ссылок.</p><button className="secondary-button" onClick={() => { setBlockToEdit(null); setTaskToEdit(null); setShowBlockDialog(true) }}>Выбрать первый блок</button></div>}</section>
        </> : <div className="empty-editor"><span>▤</span><h2>Курс создан. Начнём с первого урока?</h2><p>Добавьте урок, затем отредактируйте его название, описание и статус публикации.</p><button className="primary-button" onClick={() => { setLessonToEdit(null); setShowLessonDialog(true) }}><span>＋</span> Добавить первый урок</button></div>}
      </article>
      <section className="lesson-list" aria-label="Список уроков"><div className="lesson-list-title"><h2>Уроки</h2><button onClick={() => { setLessonToEdit(null); setShowLessonDialog(true) }}>＋</button></div>{lessons.map((lesson) => <button key={lesson.id} className={`lesson-list-item ${lesson.id === selectedLessonId ? 'selected' : ''}`} onClick={() => setSelectedLessonId(lesson.id)}><span>{lesson.orderIndex}</span><div><strong>{lesson.title}</strong><small>{lesson.isPublished ? 'Опубликован' : 'Черновик'}</small></div></button>)}</section>
    </div>
    {showLessonDialog && <LessonDialog draftKey={`${draftPrefix}:lesson:${lessonToEdit?.id ?? "new"}`} lesson={lessonToEdit} nextOrderIndex={lessons.length + 1} loading={saving} onClose={() => setShowLessonDialog(false)} onSubmit={saveLesson} />}
    {showCourseDialog && <CourseSettingsDialog draftKey={`${draftPrefix}:settings`} course={course} loading={saving} onClose={() => setShowCourseDialog(false)} onSubmit={saveCourse} />}
    {showBlockDialog && selectedLesson && <BlockDialog draftKey={`${draftPrefix}:lesson:${selectedLesson.id}:block:${blockToEdit?.id ?? "new"}`} task={taskToEdit} block={blockToEdit} nextOrderIndex={nextBlockOrderIndex(selectedLesson.blocks)} loading={saving} onClose={() => { setShowBlockDialog(false); setBlockToEdit(null) }} onSubmit={saveBlock} />}
  </section>
}

function TeacherProgressPanel({ students, loading, error, onRetry }: { students: StudentProgress[]; loading: boolean; error: string | null; onRetry: () => void }) {
  const averageProgress = students.length ? Math.round(students.reduce((total, student) => total + student.progressPercentage, 0) / students.length) : 0
  return <section className="teacher-progress"><div className="lesson-editor-head"><div><p className="eyebrow">АКТИВНОСТЬ КУРСА</p><h2>Прогресс студентов</h2><p className="teacher-progress-subtitle">Завершённые уроки и текущий процент прохождения.</p></div>{students.length > 0 && <div className="progress-summary"><span><strong>{students.length}</strong> студентов</span><span><strong>{averageProgress}%</strong> средний прогресс</span></div>}</div>{loading ? <p className="editor-placeholder">Загружаем прогресс…</p> : error ? <div className="notice">{error}<button onClick={onRetry}>Повторить</button></div> : students.length ? <div className="student-progress-table"><div className="student-progress-row table-head"><span>Студент</span><span>Уроки</span><span>Прогресс</span></div>{students.map((student) => <div className="student-progress-row" key={student.userId}><div><strong>{student.fullName}</strong><small>{student.email}</small></div><span>{student.completedLessonsCount} из {student.totalPublishedLessonsCount}</span><div className="progress-cell"><div><i style={{ width: `${Math.min(100, Math.max(0, student.progressPercentage))}%` }} /></div><strong>{student.progressPercentage}%</strong></div></div>)}</div> : <div className="student-empty"><span>◔</span><h2>Пока нет прогресса</h2><p>Здесь появятся студенты после завершения первого урока.</p></div>}</section>
}

function InvitationPanel({ invitations, loading, saving, error, onRetry, onSubmit }: { invitations: CourseInvitation[]; loading: boolean; saving: boolean; error: string | null; onRetry: () => void; onSubmit: (event: FormEvent<HTMLFormElement>) => void }) {
  return <section className="invitation-panel">
    <div className="lesson-editor-head"><div><p className="eyebrow">ПРИВАТНЫЙ ДОСТУП</p><h2>Приглашения</h2><p className="teacher-progress-subtitle">Добавьте email студента и передайте ему ссылку. Она подойдёт только для этого адреса.</p></div></div>
    <form className="invitation-form" onSubmit={onSubmit}><label>Email студента<input name="email" type="email" placeholder="student@college.ru" required /></label><button className="primary-button" disabled={saving}>{saving ? 'Создаём…' : 'Пригласить'}</button></form>
    {error ? <div className="notice">{error}<button onClick={onRetry}>Повторить</button></div> : loading ? <p className="editor-placeholder">Загружаем приглашения…</p> : invitations.length ? <div className="invitation-list">
      <div className="invitation-row invitation-head"><span>Email</span><span>Статус</span><span>Действует до</span></div>
      {invitations.map((invitation) => <div className="invitation-row" key={invitation.id}>
        <strong>{invitation.email}</strong><span className={`invitation-status ${invitation.status.toLowerCase()}`}>{invitation.status === 'PENDING' ? invitation.token ? 'Ожидает принятия' : 'Истекло' : invitation.status === 'ACCEPTED' ? 'Принято' : 'Истекло'}</span><span>{formatDate(invitation.expiresAt)}</span>
        {invitation.token && <InvitationLink token={invitation.token} email={invitation.email} />}
      </div>)}
    </div> : <div className="student-empty"><span>✉</span><h2>Приглашений ещё нет</h2><p>Добавьте email студента, чтобы предоставить доступ к приватному курсу.</p></div>}
  </section>
}

function InvitationLink({ token, email }: { token: string; email: string }) {
  const [copyMessage, setCopyMessage] = useState('')
  const link = invitationLink(token)
  async function copyLink() {
    try {
      await navigator.clipboard.writeText(link)
      setCopyMessage('Ссылка скопирована')
    } catch {
      setCopyMessage('Выделите ссылку и скопируйте вручную')
    }
  }
  return <div className="invitation-link"><label>Ссылка для {email}<input readOnly value={link} onFocus={(event) => event.currentTarget.select()} /></label><button type="button" className="secondary-button" onClick={() => void copyLink()}>Копировать</button>{copyMessage && <small role="status">{copyMessage}</small>}</div>
}

function blockContentFromForm(blockType: BlockType, form: FormData): Record<string, unknown> {
  const value = (name: string) => String(form.get(name) ?? '').trim()
  if (blockType === 'TEXT') return { text: value('text'), format: value('format') || 'PLAIN' }
  if (blockType === 'CODE') return { code: String(form.get('code') ?? ''), language: value('language') || 'text' }
  if (blockType === 'TEST') return { question: value('question'), taskType: value('taskType') || 'SINGLE_CHOICE_TEST', options: value('options').split('\n').map((option) => option.trim()).filter(Boolean) }
  if (blockType === 'IMAGE') return { url: value('url'), alt: value('alt') }
  if (blockType === 'VIDEO') return { url: value('url'), title: value('title') }
  if (blockType === 'FILE') return { url: value('url'), title: value('title'), description: value('description') }
  if (blockType === 'LINK') return { url: value('url'), title: value('title'), description: value('description') }
  return { title: value('title'), text: value('text'), variant: String(form.get('variant') ?? 'INFO') }
}

function nextBlockOrderIndex(blocks: LessonBlock[]): number {
  return blocks.reduce((maximum, block) => Math.max(maximum, block.orderIndex), 0) + 1
}

function contentValue(content: Record<string, unknown>, key: string): string {
  const value = content[key]
  return typeof value === 'string' ? value : ''
}

function blockWord(count: number): string {
  return count % 10 === 1 && count % 100 !== 11 ? 'блок' : count % 10 >= 2 && count % 10 <= 4 && (count % 100 < 10 || count % 100 >= 20) ? 'блока' : 'блоков'
}

function blockLabel(type: BlockType): string {
  return ({ TEXT: 'Текст', CODE: 'Код', TEST: 'Задание или тест', IMAGE: 'Изображение', VIDEO: 'Видео', FILE: 'Файл', LINK: 'Ссылка', CALLOUT: 'Предупреждение' })[type]
}

function blockIcon(type: BlockType): string {
  return ({ TEXT: '¶', CODE: '</>', TEST: '?', IMAGE: '▧', VIDEO: '▶', FILE: '↧', LINK: '↗', CALLOUT: '!' })[type]
}

function LessonBlockCard({ block, isFirst, isLast, disabled, onMove, onEdit, onDelete }: { block: LessonBlock; isFirst: boolean; isLast: boolean; disabled: boolean; onMove: (block: LessonBlock, direction: -1 | 1) => void; onEdit: () => void; onDelete: () => void }) {
  const title = contentValue(block.content, 'title') || contentValue(block.content, 'question') || blockLabel(block.blockType)
  const preview = contentValue(block.content, 'text') || contentValue(block.content, 'description') || contentValue(block.content, 'code') || contentValue(block.content, 'url')
  return <article className={`block-card block-${block.blockType.toLowerCase()}`}><div className="block-order"><span>{block.orderIndex}</span><button disabled={isFirst || disabled} onClick={() => onMove(block, -1)} aria-label="Переместить выше">↑</button><button disabled={isLast || disabled} onClick={() => onMove(block, 1)} aria-label="Переместить ниже">↓</button></div><div className="block-icon">{blockIcon(block.blockType)}</div><div className="block-card-body"><small>{blockLabel(block.blockType)}</small><strong>{title}</strong>{preview && <p>{preview}</p>}</div><div className="block-card-actions"><button disabled={disabled} onClick={onEdit}>Изменить</button><button className="delete-link" disabled={disabled} onClick={onDelete}>Удалить</button></div></article>
}

const editable = { onChange: () => {} }
const fieldValue = (values: DraftValues, name: string) => String(values[name] ?? '')

function BlockDialog({ draftKey, block, task, nextOrderIndex, loading, onClose, onSubmit }: { draftKey: string; block: LessonBlock | null; task: TaskEditor | null; nextOrderIndex: number; loading: boolean; onClose: () => void; onSubmit: (event: FormEvent<HTMLFormElement>) => Promise<boolean> }) {
  const content = block?.content ?? {}
  const initialValues: DraftValues = {
    blockType: block?.blockType ?? 'TEXT', orderIndex: String(block?.orderIndex ?? nextOrderIndex),
    format: contentValue(content, 'format') || 'PLAIN', text: contentValue(content, 'text'), code: contentValue(content, 'code'), language: contentValue(content, 'language'),
    question: task?.conditionText ?? contentValue(content, 'question'), taskType: task?.taskType ?? (contentValue(content, 'taskType') || 'SINGLE_CHOICE_TEST'),
    practiceLanguage: task?.practice?.language ?? 'JAVA',
    ...Object.fromEntries(Object.entries(templates).map(([id, code]) => ['starter_' + id,
      task?.practice?.language === id ? task.practice.starter : code])),
    requiredPractice: task?.practice?.required ?? false,
    examples: formatCases(task?.practice?.examples ?? []),
    hiddenTests: formatCases(task?.practice?.hidden ?? []),
    options: (task?.options ?? contentList(content, 'options')).join('\n'), correctAnswer: task?.correctAnswer ?? '',
    url: contentValue(content, 'url'), title: contentValue(content, 'title'), alt: contentValue(content, 'alt'),
    description: contentValue(content, 'description'), variant: contentValue(content, 'variant') || 'INFO',
  }
  return <EditorDialog draftKey={draftKey} initialValues={initialValues} title={block ? 'Настройте содержимое' : 'Добавьте материал'} eyebrow={block ? 'РЕДАКТИРОВАНИЕ БЛОКА' : 'НОВЫЙ БЛОК'} icon="¶" loading={loading} onClose={onClose} onSubmit={onSubmit} submitLabel={block ? 'Сохранить блок' : 'Добавить блок'}>
    {(values, update) => <>
      {task?.hasAttempts && <p className="editor-hint">У задания есть сохранённые попытки. Можно изменить порядок блока. Для изменения задания создайте новый блок.</p>}
      <label>Тип блока<select name="blockType" value={fieldValue(values, 'blockType')} {...editable} disabled={task?.hasAttempts}>{(['TEXT', 'CODE', 'TEST', 'IMAGE', 'VIDEO', 'FILE', 'LINK', 'CALLOUT'] as BlockType[]).map((item) => <option key={item} value={item}>{blockLabel(item)}</option>)}</select>{task?.hasAttempts && <input type="hidden" name="blockType" value="TEST" />}</label>
      <fieldset className="editor-fields" disabled={task?.hasAttempts}><BlockFields type={task?.hasAttempts ? 'TEST' : fieldValue(values, 'blockType') as BlockType} values={task?.hasAttempts ? initialValues : values} update={update} /></fieldset>
      <label>Порядок в уроке<input name="orderIndex" type="number" min="1" value={fieldValue(values, 'orderIndex')} {...editable} required /></label>
    </>}
  </EditorDialog>
}

function BlockFields({ type, values, update }: { type: BlockType; values: DraftValues; update: (patch: DraftValues) => void }) {
  const [preview, setPreview] = useState(false)
  const v = (name: string) => fieldValue(values, name)
  if (type === 'TEXT') return <><label>Формат<select name="format" value={v('format')} {...editable}><option value="PLAIN">Обычный текст</option><option value="MARKDOWN">Текст с разметкой</option></select></label><label>Текст<textarea name="text" value={v('text')} {...editable} rows={12} required /></label>{v('format') === 'MARKDOWN' && <p className="editor-hint">Поддерживаются # заголовки (до трёх уровней), **жирный**, *курсив*, `код`, списки с «-» и «1.», цитаты с «&gt;» и код между строками из трёх обратных кавычек.</p>}<button type="button" className="secondary-button" onClick={() => setPreview(!preview)}>{preview ? 'Скрыть предпросмотр' : 'Предпросмотр текста'}</button>{preview && <div className="text-editor-preview"><LessonText text={v('text')} formatted={v('format') === 'MARKDOWN'} /></div>}</>
  if (type === 'CODE') return <><label>Пример кода<textarea className="code-input" name="code" value={v('code')} {...editable} spellCheck={false} rows={12} required /></label><label>Язык<input name="language" value={v('language')} {...editable} placeholder="Java, SQL, JavaScript…" /></label><p className="editor-hint">Этот блок показывает готовый пример. Для проверки решений выберите «Задание или тест» → «Практика с кодом».</p></>
  if (type === 'TEST') return <>
    <label>Тип задания<select name="taskType" value={v('taskType')} {...editable}>
      <option value="SINGLE_CHOICE_TEST">Тест с одним правильным ответом</option>
      <option value="SHORT_TEXT">Короткий текстовый ответ</option>
      <option value="METHOD">Практика с кодом</option>
    </select></label>
    {v('taskType') === 'METHOD' ? <PracticeFields values={values} update={update} /> : <>
      <label>Вопрос<textarea name="question" value={v('question')} {...editable} rows={3} required /></label>
      {v('taskType') === 'SINGLE_CHOICE_TEST' && <label>Варианты ответа <span className="optional">по одному в строке, минимум два разных</span><textarea name="options" value={v('options')} {...editable} rows={4} required /></label>}
      <label>Правильный ответ <span className="optional">доступен только редакторам курса</span><input name="correctAnswer" value={v('correctAnswer')} {...editable} required /></label>
    </>}
  </>
  if (type === 'IMAGE' || type === 'VIDEO' || type === 'FILE') {
    const accept = type === 'IMAGE' ? 'image/jpeg,image/png,image/gif' : type === 'VIDEO' ? 'video/mp4,video/webm' : 'application/pdf,image/jpeg,image/png,image/gif,video/mp4,video/webm'
    return <><label>{type === 'IMAGE' ? 'Изображение' : type === 'VIDEO' ? 'Видео' : 'Файл'} с устройства <span className="optional">до 50 МБ</span><input key={type} name="mediaFile" type="file" accept={accept} /></label><p className="upload-or">или укажите ссылку</p><label>Ссылка<input name="url" type={v('url').startsWith('/api/v1/files/') ? 'text' : 'url'} value={v('url')} {...editable} placeholder="https://…" /></label>{type === 'IMAGE' ? <label>Альтернативный текст<input name="alt" value={v('alt')} {...editable} /></label> : <label>Название<input name="title" value={v('title')} {...editable} /></label>}{type === 'FILE' && <label>Описание<textarea name="description" value={v('description')} {...editable} rows={3} /></label>}</>
  }
  if (type === 'LINK') return <><label>Ссылка<input name="url" type="url" value={v('url')} {...editable} required /></label><label>Название<input name="title" value={v('title')} {...editable} required /></label><label>Описание<textarea name="description" value={v('description')} {...editable} rows={3} /></label></>
  return <><label>Заголовок<input name="title" value={v('title')} {...editable} required /></label><label>Текст<textarea name="text" value={v('text')} {...editable} rows={5} required /></label><label>Тип сообщения<select name="variant" value={v('variant')} {...editable}><option value="INFO">Информация</option><option value="WARNING">Предупреждение</option><option value="SUCCESS">Совет</option></select></label></>
}

function LessonDialog({ draftKey, lesson, nextOrderIndex, loading, onClose, onSubmit }: { draftKey: string; lesson: Lesson | null; nextOrderIndex: number; loading: boolean; onClose: () => void; onSubmit: (event: FormEvent<HTMLFormElement>) => Promise<boolean> }) {
  return <EditorDialog draftKey={draftKey} initialValues={{ title: lesson?.title ?? '', description: lesson?.description ?? '', orderIndex: String(lesson?.orderIndex ?? nextOrderIndex), isPublished: lesson?.isPublished ?? false }} title={lesson ? 'Измените урок' : 'Добавьте урок'} eyebrow="СТРУКТУРА КУРСА" icon="▤" loading={loading} onClose={onClose} onSubmit={onSubmit} submitLabel={lesson ? 'Сохранить урок' : 'Добавить урок'}>
    {(values) => <><label>Название урока<input name="title" value={fieldValue(values, 'title')} {...editable} maxLength={255} required autoFocus /></label><label>Описание<textarea name="description" value={fieldValue(values, 'description')} {...editable} rows={4} /></label><label>Порядок в курсе<input name="orderIndex" type="number" min="1" value={fieldValue(values, 'orderIndex')} {...editable} required /></label>{lesson && <label className="publish-choice"><input name="isPublished" type="checkbox" checked={Boolean(values.isPublished)} {...editable} /><span><strong>Опубликовать урок</strong><small>Студенты с доступом к опубликованному курсу смогут открыть этот урок.</small></span></label>}</>}
  </EditorDialog>
}

function CourseSettingsDialog({ draftKey, course, loading, onClose, onSubmit }: { draftKey: string; course: Course; loading: boolean; onClose: () => void; onSubmit: (event: FormEvent<HTMLFormElement>) => Promise<boolean> }) {
  return <EditorDialog draftKey={draftKey} initialValues={{ title: course.title, description: course.description ?? '', discipline: course.discipline ?? '', coverUrl: course.coverUrl ?? '', visibility: course.visibility }} title="Сведения о курсе" eyebrow="НАСТРОЙКИ КУРСА" icon="⚙" loading={loading} onClose={onClose} onSubmit={onSubmit} submitLabel="Сохранить изменения">
    {(values) => <><label>Название курса<input name="title" value={fieldValue(values, 'title')} {...editable} maxLength={255} required autoFocus /></label><label>Краткое описание<textarea name="description" value={fieldValue(values, 'description')} {...editable} maxLength={2000} rows={4} /></label><div className="form-row"><label>Дисциплина<input name="discipline" value={fieldValue(values, 'discipline')} {...editable} maxLength={100} /></label><label>Обложка<input name="coverUrl" type="url" value={fieldValue(values, 'coverUrl')} {...editable} placeholder="https://…" /></label></div><fieldset><legend>Доступ к курсу</legend>{(['PUBLIC', 'PRIVATE'] as const).map((visibility) => <label className="choice" key={visibility}><input type="radio" name="visibility" value={visibility} checked={values.visibility === visibility} {...editable} /><span><strong>{visibility === 'PUBLIC' ? 'Публичный' : 'Приватный'}</strong><small>{visibility === 'PUBLIC' ? 'Доступен после публикации' : 'Доступен приглашённым студентам'}</small></span></label>)}</fieldset></>}
  </EditorDialog>
}

function CourseCard({ course, metrics, accent, onOpen }: { course: Course; metrics?: CourseMetrics[number]; accent: number; onOpen: () => void }) {
  return <article className="course-card">
    <div className={`course-cover accent-${accent}`} style={course.coverUrl ? { backgroundImage: `linear-gradient(120deg, rgba(17,27,52,.28), rgba(17,27,52,.66)), url(${course.coverUrl})` } : undefined}>
      <span className={`status ${course.status.toLowerCase()}`}>{statusLabel(course.status)}</span>
      <button aria-label={`Действия с курсом ${course.title}`} onClick={onOpen}>•••</button>
      {!course.coverUrl && <span className="cover-glyph">{accent === 0 ? '⌘' : accent === 1 ? '◈' : '↗'}</span>}
    </div>
    <div className="course-body">
      <p className="discipline">{course.discipline || 'Без дисциплины'} <span>•</span> обновлён {formatDate(course.updatedAt)}</p>
      <h3>{course.title}</h3>
      <p className="description">{course.description || 'Добавьте описание, чтобы студентам было понятнее, о чём этот курс.'}</p>
      <div className="course-meta"><span>▤ {metrics?.lessons ?? '—'} уроков</span><span>◉ {metrics?.students ?? '—'} студентов</span></div>
      <div className="progress-line"><span style={{ width: `${metrics?.averageProgress ?? 0}%` }} /></div>
      <div className="course-footer"><small>{metrics?.averageProgress == null ? 'Прогресс появится после начала обучения' : `Средний прогресс: ${metrics.averageProgress}%`}</small><button onClick={onOpen}>Открыть <span>→</span></button></div>
    </div>
  </article>
}

export default App
