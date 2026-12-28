export const workspaceNavigation = [
  { path: '/workspace', label: '工作台', icon: 'home' },
  { path: '/servers', label: '服务器', icon: 'server' },
  { path: '/projects', label: '项目', icon: 'cube' },
  { path: '/works', label: '作品', icon: 'file' },
  { path: '/me/profile', label: '我的', icon: 'user' },

] as const

export const discoveryNavigation = [
  { path: '/announcements', label: '公告中心', icon: 'bell' },
  { path: '/polls', label: '投票中心', icon: 'check' },
  { path: '/works', label: '作品广场', icon: 'file' },
  { path: '/people', label: '人员目录', icon: 'users' },
  { path: '/activity', label: '游戏统计', icon: 'activity' },
] as const

export const personalNavigation = [
  { path: '/me/profile', label: '个人资料', icon: 'user' },
  { path: '/me/access', label: '我的访问资格', icon: 'key' },
  { path: '/me/security', label: '会话与安全', icon: 'shield' },
  { path: '/me/projects', label: '我的项目邀请', icon: 'ticket' },
  { path: '/me/tasks', label: '我的任务', icon: 'check' },
  { path: '/onboarding', label: '入站与邀请', icon: 'ticket' },
] as const

export function isManagementOverviewPath(path: string) {
  return path === '/manage' || path === '/manage/'
}

export const managementNavigation = [
  {
    id: 'governance', label: '平台治理', items: [
      { scope: 'PLATFORM', path: '/admin/members', label: '成员访问治理', icon: 'users' },
      { scope: 'PLATFORM', path: '/admin/invitations', label: '邀请管理', icon: 'ticket' },
      { scope: 'PLATFORM', path: '/admin/administrators', label: '平台管理员', icon: 'shield' },
      { scope: 'PLATFORM', path: '/admin/visitor-access', label: '访客授权', icon: 'key' },
    ],
  },
  {
    id: 'game', label: '游戏服务', items: [
      { scope: 'SERVER', path: '/manage/servers', label: '服务器管理', icon: 'server' },
      { scope: 'SERVER', path: '/manage/whitelist', label: '白名单申请', icon: 'check' },
      { scope: 'SERVER', path: '/manage/server-entitlements', label: '权益台账', icon: 'key' },
      { scope: 'SERVER', path: '/manage/server-moderation', label: '封禁与申诉', icon: 'shield' },
      { scope: 'PLATFORM', path: '/admin/gateways', label: '网关管理', icon: 'network' },
    ],
  },
  {
    id: 'community', label: '社区内容', items: [
      { scope: 'PLATFORM', path: '/manage/projects', label: '项目管理', icon: 'cube' },
      { scope: 'PLATFORM', path: '/manage/works', label: '作品管理', icon: 'file' },
      { scope: 'SERVER', path: '/manage/announcements', label: '公告管理', icon: 'bell' },
      { scope: 'SERVER', path: '/manage/polls', label: '投票管理', icon: 'check' },
    ],
  },
  {
    id: 'system', label: '系统管理', items: [
      { scope: 'PLATFORM', path: '/admin/operations', label: '执行与运行状态', icon: 'activity' },
      { scope: 'PLATFORM', path: '/admin/storage', label: '文件与存储', icon: 'cube' },
      { scope: 'PLATFORM', path: '/admin/delivery', label: '消息投递', icon: 'bell' },
      { scope: 'PLATFORM', path: '/admin/audit', label: '审计与保留', icon: 'file' },
    ],
  },
] as const
