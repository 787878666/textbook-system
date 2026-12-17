export const ROLE_LABELS = {
  STUDENT: '学生',
  TEACHER: '教师',
  ADMIN: '教务管理员'
}

export const ROLE_OPTIONS = [
  { value: 'STUDENT', label: '学生' },
  { value: 'TEACHER', label: '教师' },
  { value: 'ADMIN', label: '教务管理员' }
]

export function homePath(role) {
  if (role === 'ADMIN') return '/admin/users'
  if (role === 'TEACHER') return '/teacher/selections'
  return '/home'
}

export function clearLoginStorage() {
  localStorage.removeItem('token')
  localStorage.removeItem('id')
  localStorage.removeItem('username')
  localStorage.removeItem('realName')
  localStorage.removeItem('role')
}
