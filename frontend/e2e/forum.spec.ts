import { expect, type Page } from '@playwright/test'
import { csrfHeaders, test, type ForumData } from './forum-fixture'
import type { Board, CommentPage, Post, PostPage, User } from '../src/api/client'

async function login(page: Page, userId = '1003') {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(userId)
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
}

// Stop the current app before removing its session so background 401s can't redirect it.
async function leaveSession(page: Page) {
  await page.goto('about:blank')
  await page.context().clearCookies()
}

async function createDiscussion(forum: ForumData) {
  const post = await forum.createPost({ authorId: 1004, title: '软件工程课程设计，找一位前端伙伴' })
  await forum.createComment(post, '有移动端的原型吗？', 1003)
  await forum.createComment(post, '有的，可以一起看看。')
  return post
}

async function expectBoardFeed(
  page: Page,
  board: Board,
  post: Post,
  navigate: () => Promise<unknown>,
) {
  await expect(page.locator('.feed')).toHaveAttribute('aria-busy', 'false')
  // Compare with the response rendered by this navigation, not a later API read:
  // other browser tests can publish or moderate posts in the same board concurrently.
  const loaded = page.waitForResponse((response) => {
    const url = new URL(response.url())
    return (
      response.request().method() === 'GET' &&
      url.pathname === '/api/v1/posts' &&
      url.searchParams.get('boardId') === String(board.id) &&
      url.searchParams.get('page') === '1' &&
      !url.searchParams.has('keyword') &&
      !url.searchParams.has('campus')
    )
  })
  await navigate()
  const response = await loaded
  expect(response.ok()).toBe(true)
  const { items, page: currentPage }: PostPage = await response.json()
  expect(currentPage).toBe(1)
  const published = items.find((item) => item.id === post.id)
  expect(published).toMatchObject({ title: post.title, campus: post.campus })
  expect(items.every((post) => post.boardId === board.id)).toBe(true)
  await expect(page.getByRole('heading', { name: board.name, exact: true })).toBeVisible()
  await expect(page.locator('article h3')).toHaveText(items.map((post) => post.title))
  const campuses = { SIPING: '四平路', JIADING: '嘉定', HUXI: '沪西', HUBEI: '沪北' }
  const entry = page.getByRole('article').filter({
    has: page.getByRole('link', { name: post.title, exact: true }),
  })
  await expect(entry.locator('.campus')).toHaveText(campuses[post.campus])
  await expect(entry.locator('.comments')).toContainText(published!.commentCount + ' 条评论')
}

test('US-03 四个板块显示对应的帖子、校区和受保护的发帖与详情入口', async ({
  page,
  forum,
}, info) => {
  await login(page)
  // Administrators may create boards in another browser test; exercise the four stable fixtures.
  const boards: Board[] = (await (await page.request.get('/api/v1/boards')).json()).items.filter(
    (board: Board) => ['team-up', 'study', 'campus', 'events'].includes(board.code),
  )
  const nav = page.getByRole('navigation', { name: '校园板块' })
  expect(boards.map((board) => board.name)).toEqual([
    '课程组队',
    '学习交流',
    '校园生活',
    '活动信息',
  ])
  const posts: Post[] = []
  for (const board of boards) {
    const created = await forum.createPost({ board: board.code })
    if (board.code === 'team-up') await forum.createComment(created, '一起参加')
    posts.push(created)
    const tab = nav.getByRole('link', { name: board.name })
    await expectBoardFeed(page, board, created, () => tab.click())
    await expect(tab).toHaveAttribute('aria-current', 'page')
    await expect(nav.locator('[aria-current=page]')).toHaveCount(1)
    await expect(page.getByRole('link', { name: '发帖' })).toHaveAttribute(
      'href',
      '/posts/new?boardId=' + board.id,
    )
    if (board.code === 'team-up') {
      await page.screenshot({ path: info.outputPath('forum-desktop.png'), fullPage: true })
    }
  }

  const selected = boards[3]!
  await page.reload()
  await expect(page.getByRole('heading', { name: selected.name, exact: true })).toBeVisible()
  await page.getByRole('link', { name: '发帖' }).click()
  await expect(page).toHaveURL(new RegExp('/posts/new[?]boardId=' + selected.id + '$'))
  await page.getByRole('link', { name: '返回广场' }).click()
  await expect(page.getByRole('heading', { name: selected.name, exact: true })).toBeVisible()
  const post = posts.find((item) => item.boardId === selected.id)!
  await page.getByRole('link', { name: post.title, exact: true }).click()
  await expect(page).toHaveURL(`/posts/${post.id}?boardId=${selected.id}`)
  await expect(page.getByRole('heading', { name: '帖子详情' })).toBeVisible()
  await page.goBack()
  await expect(page.getByRole('heading', { name: selected.name, exact: true })).toBeVisible()
  await leaveSession(page)
  expect((await page.request.get('/api/v1/posts')).status()).toBe(401)
  for (const path of ['/', '/posts/new', '/posts/' + post.id]) {
    await page.goto(path)
    await expect(page).toHaveURL(/\/login$/)
  }
})

test('US-03 手机端可切换板块，从无效板块和空页恢复', async ({ page, forum }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  const studyPost = await forum.createPost({ board: 'study', campus: 'SIPING' })
  const teamPost = await forum.createPost({ board: 'team-up' })
  await login(page)
  const boards: Board[] = (await (await page.request.get('/api/v1/boards')).json()).items
  const study = boards.find((board) => board.code === 'study')!
  const team = boards.find((board) => board.code === 'team-up')!
  await page.goto('/?boardId=999999')
  await expect(page.getByRole('alert')).toContainText('板块不存在或已停用')
  await expect(page.getByRole('link', { name: '发帖' })).toHaveCount(0)
  await expectBoardFeed(page, study, studyPost, () =>
    page.getByRole('link', { name: study.name, exact: true }).click(),
  )
  await page.goto(page.url() + '&page=999999')
  await expect(page.getByRole('article')).toHaveCount(0)
  await expectBoardFeed(page, study, studyPost, () =>
    page.getByRole('link', { name: '回到第一页' }).click(),
  )
  await expectBoardFeed(page, team, teamPost, () =>
    page.getByRole('link', { name: team.name, exact: true }).click(),
  )
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('forum-mobile.png'), fullPage: true })
})

test('US-04 切换发帖板块，发布后刷新详情并从对应广场重新打开', async ({ page, forum }, info) => {
  await login(page)
  const user: User = await (await page.request.get('/api/v1/auth/me')).json()
  const boards: Board[] = (await (await page.request.get('/api/v1/boards')).json()).items
  const target = boards.find((board) => board.code === 'events')!
  await page.getByRole('link', { name: '发帖' }).click()
  const board = page.getByLabel('板块', { exact: true })
  await expect(board).toHaveValue(String(boards[0]!.id))
  await board.selectOption(String(target.id))
  await page.getByLabel('校区', { exact: true }).selectOption({ label: '沪北' })
  const title = '周末读书会 ' + crypto.randomUUID()
  const body = '  周六下午三点，图书馆门口见。\n请带一本书 📚 <b>欢迎参加</b>  '
  await page.getByLabel('标题', { exact: true }).fill('　' + title + ' ')
  await page.getByLabel('正文', { exact: true }).fill(body)
  await page.screenshot({ path: info.outputPath('post-compose.png'), fullPage: true })
  const created = page.waitForResponse(
    (response) =>
      response.url().endsWith('/api/v1/posts') && response.request().method() === 'POST',
  )
  await page.getByRole('button', { name: '发布帖子' }).click()
  const response = await created
  expect(response.status()).toBe(201)
  const post: Post = await response.json()
  forum.trackPost(post)
  expect(post).toMatchObject({
    title,
    body,
    boardId: target.id,
    campus: 'HUBEI',
    author: { id: user.id },
  })
  await expect(page).toHaveURL(new RegExp('/posts/' + post.id + '[?]boardId=' + target.id + '$'))
  const article = page.getByRole('article')
  await expect(article.getByRole('heading', { name: title })).toBeVisible()
  await page.reload()
  await expect(article.locator('.author')).toContainText(user.displayName)
  await expect(article.locator('time')).toHaveAttribute('datetime', post.createdAt)
  await expect(article.locator('p')).toHaveJSProperty('textContent', body)
  await expect(article.locator('b')).toHaveCount(0)
  await expect(article).toContainText('沪北')
  await expect(article).toContainText(target.name)
  await page.getByRole('link', { name: '返回广场' }).click()
  await expect(page.getByRole('heading', { name: target.name, exact: true })).toBeVisible()
  await page.reload()
  const entry = page.getByRole('link', { name: title, exact: true })
  await expect(entry).toHaveCount(1)
  await entry.click()
  await expect(page.getByRole('heading', { name: '帖子详情' })).toBeVisible()
  await expect(article.locator('p')).toHaveJSProperty('textContent', body)
  await page.setViewportSize({ width: 375, height: 812 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('post-published-mobile.png'), fullPage: true })
})

test('US-04 手机端拒绝空白，结果不明时保留输入且不自动重发', async ({ page }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await login(page)
  await page.getByRole('link', { name: '发帖' }).click()
  await page.getByLabel('校区', { exact: true }).selectOption({ label: '嘉定' })
  await page.getByLabel('标题', { exact: true }).fill('约自习')
  const body = page.getByLabel('正文', { exact: true })
  const publish = page.getByRole('button', { name: '发布帖子' })
  let writes = 0
  await page.route('**/api/v1/posts', async (route) => {
    writes++
    await route.fulfill({
      status: 500,
      json: { code: 'INTERNAL_ERROR', status: 500, message: '保存异常' },
    })
  })
  await body.fill('　 ')
  await publish.click()
  await expect(page.getByRole('alert')).toContainText('正文不能为空')
  expect(writes).toBe(0)
  await body.fill('明天在图书馆复习。')
  await publish.click()
  await expect(page.getByRole('alert')).toContainText('无法确认发布结果')
  await expect(body).toHaveValue('明天在图书馆复习。')
  await expect(page).toHaveURL(/\/posts\/new/)
  await expect(publish).toBeEnabled()
  expect(writes).toBe(1)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('post-recovery-mobile.png'), fullPage: true })
})

test('US-07 作者修改四项内容，刷新详情并核对新旧板块', async ({ page, forum }, info) => {
  await login(page)

  const boards: Board[] = (await (await page.request.get('/api/v1/boards')).json()).items
  const source = boards.find((board) => board.code === 'events')!
  const target = boards.find((board) => board.code === 'campus')!
  const remaining = await forum.createPost({ board: source.code })
  const post = await forum.createPost({
    board: source.code,
    title: '周末骑行',
    body: '周六出发。',
    campus: 'SIPING',
  })
  const path = '/posts/' + post.id
  await page.goto(path + '?boardId=' + source.id + '&page=3')
  await page.getByRole('link', { name: '编辑帖子' }).click()
  await expect(page.getByRole('heading', { name: '编辑帖子' })).toBeVisible()
  await page.reload()
  const board = page.getByLabel('板块', { exact: true })
  const campus = page.getByLabel('校区', { exact: true })
  const title = page.getByLabel('标题', { exact: true })
  const body = page.getByLabel('正文', { exact: true })
  await expect(board).toHaveValue(String(source.id))
  await expect(campus).toHaveValue(post.campus)
  await expect(title).toHaveValue(post.title)
  await expect(body).toHaveValue(post.body)
  const changed = {
    title: '改期通知 ' + post.id,
    body: '  周日出发 🚲\n<b>带好头盔</b>  ',
    boardId: target.id,
    campus: 'JIADING',
  }
  await board.selectOption(String(changed.boardId))
  await campus.selectOption(changed.campus)
  await title.fill('　' + changed.title + ' ')
  await body.fill(changed.body)
  await page.screenshot({ path: info.outputPath('post-edit.png'), fullPage: true })
  const saved = page.waitForResponse(
    (response) =>
      response.url().endsWith('/api/v1' + path) && response.request().method() === 'PUT',
  )
  await page.getByRole('button', { name: '保存修改' }).click()
  const response = await saved
  expect(response.status()).toBe(200)
  expect(response.request().postDataJSON()).toEqual(changed)
  expect(await response.json()).toMatchObject({
    ...changed,
    id: post.id,
    author: { id: post.author.id },
    createdAt: post.createdAt,
  })
  await expect(page).toHaveURL(path + '?boardId=' + target.id)
  const article = page.getByRole('article')
  await expect(article.getByRole('heading')).toHaveText(changed.title)
  await page.reload()
  await expect(article.locator('time')).toHaveAttribute('datetime', post.createdAt)
  await expect(article.locator('.author')).toHaveText(post.author.displayName)
  await expect(article.locator('p')).toHaveJSProperty('textContent', changed.body)
  await expect(article.locator('b')).toHaveCount(0)
  await expect(article).toContainText('嘉定')
  await expect(article).toContainText(target.name)
  await page.getByRole('link', { name: '返回广场' }).click()
  const entry = page.getByRole('article').filter({ hasText: changed.title })
  await expect(entry).toHaveCount(1)
  await expect(entry).toContainText('周日出发')
  await expect(entry).toContainText('嘉定')
  await page.getByRole('link', { name: source.name, exact: true }).click()
  await expect(page.getByRole('heading', { name: source.name, exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: remaining.title, exact: true })).toBeVisible()
  await expect(entry).toHaveCount(0)
  await expect(page.getByRole('link', { name: post.title, exact: true })).toHaveCount(0)
})

test('US-07 非作者手动访问编辑页和携带有效 CSRF 的 PUT 都被拒绝', async ({ page, forum }) => {
  const post = await forum.createPost({ authorId: 1004 })
  await login(page)
  const path = '/api/v1/posts/' + post.id
  const before: Post = await (await page.request.get(path)).json()
  expect(before.permissions.canEdit).toBe(false)
  await page.goto('/posts/' + post.id)
  await expect(page.getByRole('article')).toContainText(before.title)
  await expect(page.getByRole('link', { name: '编辑帖子' })).toHaveCount(0)
  await page.goto(`/posts/${post.id}/edit`)
  await expect(page.getByRole('alert')).toContainText('只能编辑本人')
  await expect(page.getByLabel('正文', { exact: true })).toHaveCount(0)
  const denied = await page.request.put(path, {
    headers: await csrfHeaders(page.request),
    data: { title: '越权修改', body: '不应保存', campus: before.campus, boardId: before.boardId },
  })
  expect(denied.status()).toBe(403)
  expect((await denied.json()).code).toBe('FORBIDDEN')
  expect(await (await page.request.get(path)).json()).toMatchObject({
    ...before,
    author: { id: before.author.id },
  })
  await leaveSession(page)
  await page.goto(`/posts/${post.id}/edit`)
  await expect(page).toHaveURL(/\/login$/)
})

test('US-07 手机端保存异常保留输入，取消编辑恢复原帖与评论', async ({ page, forum }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await login(page)
  const before = await forum.createPost({
    title: '一起完成城市街区的声音地图',
    body: '周末去采样。',
  })
  await forum.createComment(before, '我可以带录音设备。', 1004)
  await page.goto(`/posts/${before.id}/edit`)
  const body = page.getByLabel('正文', { exact: true })
  await expect(body).toHaveValue(before.body)
  let writes = 0
  await page.route(`**/api/v1/posts/${before.id}`, async (route) => {
    if (route.request().method() !== 'PUT') return route.continue()
    writes++
    await route.fulfill({
      status: 500,
      json: { code: 'INTERNAL_ERROR', status: 500, message: '保存异常' },
    })
  })
  await body.fill('新的路线')
  await page.getByRole('button', { name: '保存修改' }).click()
  await expect(page.getByRole('alert')).toContainText('无法确认保存结果')
  await expect(body).toHaveValue('新的路线')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('post-edit-mobile.png'), fullPage: true })
  await page.getByRole('link', { name: '取消编辑' }).click()
  await expect(page.getByRole('article').locator('p')).toHaveText(before.body)
  await expect(page.getByText('我可以带录音设备。')).toBeVisible()
  expect(writes).toBe(1)
})

test('US-05 从广场读取公开评论，从帖子和作者主页进入同一私聊', async ({ page, forum }, info) => {
  const post = await createDiscussion(forum)
  await login(page)
  await page.getByRole('link', { name: post.title, exact: true }).click()
  await expect(page.getByRole('heading', { name: '帖子详情', exact: true })).toBeVisible()
  const article = page.getByRole('article')
  const comments = page.getByRole('region', { name: /全部评论/ })
  const path = '/api/v1/posts/' + post.id
  const detail: Post = await (await page.request.get(path)).json()
  const result: CommentPage = await (await page.request.get(path + '/comments')).json()
  expect(detail.permissions.canChatWithAuthor).toBe(true)
  expect(result.total).toBe(detail.commentCount)
  expect(result.items.map((item) => item.body)).toEqual([
    '有移动端的原型吗？',
    '有的，可以一起看看。',
  ])
  await expect(article.getByRole('heading')).toHaveText(detail.title)
  await expect(article.locator('p')).toHaveText(detail.body)
  await expect(article.locator('.author')).toHaveText(detail.author.displayName)
  await expect(article).toContainText('课程组队')
  await expect(article).toContainText('嘉定')
  await expect(comments.getByRole('listitem')).toHaveCount(2)
  await expect(comments.locator('p')).toHaveText(result.items.map((item) => item.body))
  await expect(comments.locator('.author')).toHaveText(
    result.items.map((item) => item.author.displayName),
  )
  await expect(comments.locator('time').first()).toHaveAttribute(
    'datetime',
    result.items[0]!.createdAt,
  )
  await expect(comments.getByRole('listitem').last()).toContainText('楼主')
  await page.screenshot({ path: info.outputPath('post-detail.png'), fullPage: true })
  await article.getByRole('link', { name: '2 条评论' }).click()
  await expect(comments).toBeInViewport()
  await article.getByRole('button', { name: '私聊' }).click()
  await expect(page).toHaveURL(/\/chat\/\d+$/)
  const url = page.url()
  const conversation = await page.request.get('/api/v1/chat/conversations/' + url.split('/').pop())
  expect((await conversation.json()).peer.id).toBe(detail.author.id)
  await page.goto('/posts/' + post.id)
  await comments.locator('.author').last().click()
  await expect(page).toHaveURL('/users/' + detail.author.id)
  await page.getByRole('button', { name: '私聊', exact: true }).click()
  await expect(page).toHaveURL(url)
})

test('US-05 手机端评论翻页恢复、自聊拒绝、帖子不可见和匿名访问', async ({
  page,
  request,
  forum,
}, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await login(page)
  const post = await forum.createPost()
  await forum.createComment(post, '我可以带录音设备。', 1004)
  const query = `?boardId=${post.boardId}&page=3`
  const detail = '/posts/' + post.id + query
  await page.goto(detail + '&commentPage=999')
  await expect(page.getByText('这一页暂无评论。', { exact: false })).toBeVisible()
  await page.getByRole('link', { name: '回到第一页' }).click()
  await expect(page).toHaveURL(detail)
  await expect(page.getByText('我可以带录音设备。')).toBeVisible()
  await expect(page.getByRole('link', { name: '返回广场' })).toHaveAttribute('href', '/' + query)
  await page.reload()
  await expect(page.getByText('我可以带录音设备。')).toBeVisible()
  await expect(page.getByRole('button', { name: '私聊', exact: true })).toBeDisabled()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('post-detail-mobile.png'), fullPage: true })
  const self = await page.request.post('/api/v1/chat/conversations', {
    headers: await csrfHeaders(page.request),
    data: { targetUserId: 1003 },
  })
  expect(self.status()).toBe(409)
  expect((await self.json()).code).toBe('SELF_CHAT')
  expect((await request.get(`/api/v1/posts/${post.id}/comments`)).status()).toBe(401)
  const deleted = await page.request.delete(`/api/v1/posts/${post.id}`, {
    headers: await csrfHeaders(page.request),
  })
  expect(deleted.status()).toBe(204)
  await page.reload()
  await expect(page.getByRole('alert')).toContainText('帖子不存在或已不可见')
  await expect(page.getByRole('article')).toHaveCount(0)
  await expect(page.locator('#comments')).toHaveCount(0)
})

test('US-05 评论分页可刷新和回退，保留广场页码', async ({ page, forum }) => {
  await login(page)
  const post = await createDiscussion(forum)
  const query = `?boardId=${post.boardId}&page=2`
  const detail = '/posts/' + post.id + query
  // Use the real API with a smaller page so both comments span two pages.
  await page.route(`**/api/v1/posts/${post.id}/comments?*`, async (route) => {
    const url = new URL(route.request().url())
    url.searchParams.set('size', '1')
    await route.continue({ url: url.href })
  })
  await page.goto(detail)
  const comments = page.getByRole('region', { name: /全部评论/ })
  await expect(comments.locator('p')).toHaveText(['有移动端的原型吗？'])
  await comments.getByRole('link', { name: '下一页' }).click()
  await expect(page).toHaveURL(detail + '&commentPage=2')
  await expect(comments.locator('p')).toHaveText(['有的，可以一起看看。'])
  await page.reload()
  await expect(comments.locator('p')).toHaveText(['有的，可以一起看看。'])
  await comments.getByRole('link', { name: '上一页' }).click()
  await expect(comments.locator('p')).toHaveText(['有移动端的原型吗？'])
  await expect(page.getByRole('link', { name: '返回广场' })).toHaveAttribute('href', '/' + query)
})

test('US-05 详情打开后拉黑，私聊提交再次校验且刷新后入口禁用', async ({ page, forum }) => {
  await login(page)
  const post = await forum.createPost({ authorId: 1002 })
  await forum.createComment(post, '有移动端的原型吗？', 1003)
  await page.goto('/posts/' + post.id)
  const chat = page.getByRole('article').getByRole('button', { name: '私聊' })
  await expect(chat).toBeEnabled()
  const headers = await csrfHeaders(page.request)
  const path = '/api/v1/chat/blocks/' + post.author.id
  expect((await page.request.put(path, { headers })).ok()).toBe(true)
  try {
    const rejected = page.waitForResponse(
      (response) =>
        response.url().endsWith('/api/v1/chat/conversations') &&
        response.request().method() === 'POST',
    )
    await chat.click()
    const response = await rejected
    expect(response.status()).toBe(409)
    expect((await response.json()).code).toBe('CHAT_BLOCKED')
    await expect(page.getByRole('article').getByRole('alert')).toBeVisible()
    await page.reload()
    await expect(chat).toBeDisabled()
    await expect(page.getByText('有移动端的原型吗？')).toBeVisible()
  } finally {
    expect((await page.request.delete(path, { headers })).ok()).toBe(true)
  }
})

test.describe('US-08 删除本人内容', () => {
  async function createEvent(forum: ForumData) {
    const post = await forum.createPost({
      board: 'events',
      title: '社团体验日',
      campus: 'HUXI',
      body: '周五下午开放报名。',
    })
    const comment = await forum.createComment(post, '欢迎大家来参加！')
    const path = `/api/v1/posts/${post.id}`
    return { post, comment, path, detail: `/posts/${post.id}?boardId=${post.boardId}` }
  }

  test('取消后保留原帖，确认后列表、搜索、详情和评论均不可见', async ({ page, forum }, info) => {
    const remaining = await forum.createPost({ board: 'events' })
    const { post, comment, path, detail } = await createEvent(forum)
    await login(page)
    const headers = await csrfHeaders(page.request)
    const search = () => page.request.get('/api/v1/posts', { params: { keyword: post.title } })
    expect((await (await search()).json()).total).toBe(1)
    await page.goto(detail)
    await expect(page.locator('#comments li')).toContainText(comment.body)
    const remove = page.getByRole('button', { name: '删除帖子' })
    const requests: string[] = []
    page.on('request', (request) => {
      if (request.method() === 'DELETE') requests.push(request.url())
    })
    page.once('dialog', (dialog) => dialog.dismiss())
    await remove.click()
    await expect(page.getByRole('article')).toContainText(post.title)
    await page.screenshot({ path: info.outputPath('delete-post.png'), fullPage: true })
    expect(requests).toHaveLength(0)
    const response = page.waitForResponse(
      (r) => r.url().endsWith(path) && r.request().method() === 'DELETE',
    )
    page.once('dialog', (dialog) => dialog.accept())
    await remove.click()
    expect((await response).status()).toBe(204)
    await expect(page).toHaveURL('/?boardId=' + post.boardId)
    await expect(page.getByRole('heading', { name: '活动信息', exact: true })).toBeVisible()
    await expect(page.getByRole('link', { name: remaining.title, exact: true })).toBeVisible()
    await expect(page.getByRole('link', { name: post.title })).toHaveCount(0)
    expect(requests).toHaveLength(1)
    expect((await (await search()).json()).total).toBe(0)
    expect((await page.request.delete(path, { headers })).status()).toBe(204)
    expect((await page.request.get(path + '/comments')).status()).toBe(404)
    await page.goto(detail)
    await expect(page.getByRole('alert')).toContainText('帖子不存在或已不可见')
    await expect(page.getByRole('article')).toHaveCount(0)
    await expect(page.locator('#comments')).toHaveCount(0)
    expect(
      (await page.request.delete('/api/v1/comments/' + comment.id, { headers })).status(),
    ).toBe(204)
  })

  test('手机端只允许删除自己的评论，删除尾页唯一评论后回到前一页', async ({
    page,
    forum,
  }, info) => {
    await page.setViewportSize({ width: 375, height: 812 })
    const { post, comment, path, detail } = await createEvent(forum)
    await login(page, '1004')
    const headers = await csrfHeaders(page.request)
    for (const target of [path, '/api/v1/comments/' + comment.id]) {
      const rejected = await page.request.delete(target, { headers })
      expect(rejected.status()).toBe(403)
      expect((await rejected.json()).code).toBe('FORBIDDEN')
    }
    const reply = await page.request.post(path + '/comments', {
      headers,
      data: { body: '有名额限制吗？' },
    })
    expect(reply.status()).toBe(201)
    const ownPath = '/api/v1/comments/' + (await reply.json()).id
    expect((await page.request.delete(ownPath)).status()).toBe(403)
    await page.route(`**${path}/comments?*`, async (route) => {
      const url = new URL(route.request().url())
      url.searchParams.set('size', '1')
      await route.continue({ url: url.href })
    })
    await page.goto(detail)
    const item = page.locator('#comments li')
    await expect(item).toContainText(comment.body)
    await expect(page.getByRole('button', { name: /删除/ })).toHaveCount(0)
    await page.getByRole('link', { name: '下一页' }).click()
    await expect(item).toContainText('有名额限制吗？')
    const remove = item.getByRole('button', { name: '删除评论' })
    page.once('dialog', (dialog) => dialog.dismiss())
    await remove.click()
    await expect(page.getByRole('article')).toContainText('2 条评论')
    await page.getByLabel('评论正文').fill('草稿保留')
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.screenshot({ path: info.outputPath('delete-comment-mobile.png'), fullPage: true })
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    const response = page.waitForResponse(
      (r) => r.url().endsWith(ownPath) && r.request().method() === 'DELETE',
    )
    page.once('dialog', (dialog) => dialog.accept())
    await remove.click()
    expect((await response).status()).toBe(204)
    await expect(page).toHaveURL(detail)
    await expect(item).toContainText(comment.body)
    await expect(page.getByLabel('评论正文')).toHaveValue('草稿保留')
    await expect(page.getByRole('article')).toContainText('1 条评论')
    expect((await page.request.delete(ownPath, { headers })).status()).toBe(204)
    await page.reload()
    await expect(item).toContainText(comment.body)
    await expect(page.getByRole('link', { name: '下一页' })).toHaveCount(0)
    await page.getByRole('link', { name: '返回广场' }).click()
    await expect(page.getByRole('article').filter({ hasText: post.title })).toContainText(
      '1 条评论',
    )
  })
})

test('US-06 跨账号发表评论，进入新尾页并在刷新和广场中核对记录', async ({ page, forum }, info) => {
  const post = await forum.createPost({
    board: 'events',
    title: '校园摄影交流',
    body: '周六有同学来拍照吗？',
    campus: 'SIPING',
  })
  const { boardId, title } = post
  const path = `/api/v1/posts/${post.id}/comments`
  await forum.createComment(post, '下午两点集合。')
  await login(page, '1004')
  const author: User = await (await page.request.get('/api/v1/auth/me')).json()
  // Keep both pages on the real database and make the second comment start a new page.
  await page.route(`**${path}?*`, async (route) => {
    const url = new URL(route.request().url())
    url.searchParams.set('size', '1')
    await route.continue({ url: url.href })
  })
  await page.goto(`/posts/${post.id}?boardId=${boardId}`)
  const comments = page.getByRole('region', { name: /全部评论/ })
  await expect(comments.getByRole('listitem')).toContainText('下午两点集合。')
  await page.getByRole('link', { name: '1 条评论' }).click()
  const draft = comments.getByLabel('评论正文')
  const body = '  我可以参加！📷\n<b>在哪儿集合？</b>  '
  await draft.fill(body)
  const write = page.waitForResponse(
    (r) => r.url().endsWith(path) && r.request().method() === 'POST',
  )
  await comments.getByRole('button', { name: '发表评论' }).click()
  const response = await write
  expect(response.status()).toBe(201)
  expect(response.request().postDataJSON()).toEqual({ body })
  const saved: CommentPage['items'][number] = await response.json()
  expect(saved).toMatchObject({
    postId: post.id,
    body,
    author: { id: author.id },
    canDelete: true,
    canReport: false,
  })
  await expect(page).toHaveURL(`/posts/${post.id}?boardId=${boardId}&commentPage=2`)
  await expect(draft).toHaveValue('')
  const item = comments.getByRole('listitem')
  await expect(item.locator('p')).toHaveJSProperty('textContent', body)
  await expect(item).toBeInViewport()
  await expect(page.getByRole('article')).toContainText('2 条评论')
  await page.screenshot({ path: info.outputPath('comment-published.png'), fullPage: true })
  await page.reload()
  await expect(item.locator('.author')).toHaveText(author.displayName)
  await expect(item.locator('time')).toHaveAttribute('datetime', saved.createdAt)
  await expect(item.locator('p')).toHaveJSProperty('textContent', body)
  await expect(item.locator('b')).toHaveCount(0)
  await expect(item).not.toContainText('楼主')
  await page.getByRole('link', { name: '返回广场' }).click()
  await expect(page.getByRole('article').filter({ hasText: title })).toContainText('2 条评论')
  const result: CommentPage = await (await page.request.get(path)).json()
  expect(result.total).toBe(2)
  expect(result.items[1]).toMatchObject({ ...saved, author: { id: saved.author.id } })
})

test('US-06 手机端校验空白，提交时关闭评论后保留草稿与历史', async ({ page, forum }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await login(page)
  const post = await createDiscussion(forum)
  await page.goto('/posts/' + post.id)
  const comments = page.getByRole('region', { name: /全部评论/ })
  await expect(comments.getByRole('listitem')).toHaveCount(2)
  const draft = comments.getByLabel('评论正文')
  const publish = comments.getByRole('button', { name: '发表评论' })
  let writes = 0
  await page.route(`**/api/v1/posts/${post.id}/comments`, async (route) => {
    writes++
    await route.fulfill({
      status: 409,
      json: { code: 'COMMENTS_CLOSED', status: 409, message: '该帖已关闭评论' },
    })
  })
  await draft.fill('　 \n')
  await publish.click()
  await expect(comments.getByRole('alert')).toContainText('评论不能为空')
  expect(writes).toBe(0)
  await draft.fill('可以看看设计稿吗？')
  await publish.click()
  await expect(comments.getByRole('alert')).toContainText('草稿未发表')
  await expect(page.getByRole('article')).toContainText('已关闭评论')
  await expect(draft).toHaveValue('可以看看设计稿吗？')
  await expect(draft).not.toBeEditable()
  await expect(publish).toHaveCount(0)
  await expect(comments.getByRole('listitem')).toHaveCount(2)
  expect(writes).toBe(1)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('comment-closed-mobile.png'), fullPage: true })
})

test('US-06 服务端拒绝空白、伪造作者、缺少 CSRF 和匿名提交，评论数不变', async ({
  page,
  request,
  forum,
}) => {
  await login(page)
  const post = await forum.createPost({ authorId: 1004 })
  const existing = await forum.createComment(post, '原有评论')
  const path = `/api/v1/posts/${post.id}/comments`
  const headers = await csrfHeaders(page.request)
  const data = { body: '参加讨论' }
  const before: CommentPage = await (await page.request.get(path)).json()
  expect(before.total).toBe(1)
  expect(before.items).toMatchObject([{ id: existing.id, postId: post.id, body: existing.body }])
  for (const input of [{ body: '　\n' }, { ...data, authorId: 1001 }]) {
    const rejected = await page.request.post(path, { headers, data: input })
    expect(rejected.status()).toBe(400)
    expect((await rejected.json()).code).toBe('INVALID_REQUEST')
  }
  expect((await page.request.post(path, { data })).status()).toBe(403)
  // The request fixture has its own cookie jar. Keep the reader's session intact.
  const response = await request.post(path, { headers: await csrfHeaders(request), data })
  expect(response.status()).toBe(401)
  const after: CommentPage = await (await page.request.get(path)).json()
  // A profile or VIP update changes the embedded author even when no comment changed.
  expect(after).toMatchObject({
    ...before,
    items: before.items.map((item) => ({ ...item, author: { id: item.author.id } })),
  })
})

test.describe('US-09 搜索与校区筛选', () => {
  test('标题与正文均可命中，校区和板块取交集，清除后不再发送筛选参数', async ({
    page,
    forum,
  }, info) => {
    await login(page)
    const keyword = page.getByRole('searchbox', { name: '关键词' })
    const campus = page.getByLabel('筛选校区', { exact: true })
    const titles = page.locator('article h3')
    const marker = '设计' + crypto.randomUUID().slice(0, 12)
    const study = await forum.createPost({ board: 'study', title: '高数期末复习' })
    const { title: map } = await forum.createPost({
      title: '一起完成城市街区的声音地图',
      body: '一起设计采样路线 ' + marker,
      campus: 'SIPING',
    })
    const { title: team } = await forum.createPost({ title: '课程组队 ' + marker })
    await keyword.fill('　' + marker + ' ')
    await keyword.press('Enter')
    await expect(titles).toHaveText([team, map])
    await expect(keyword).toHaveValue(marker)
    await expect(page.getByRole('heading', { name: '全部板块' })).toBeVisible()
    await campus.selectOption({ label: '四平路' })
    await page.getByRole('button', { name: '搜索' }).click()
    await expect(titles).toHaveText([map])
    await expect(page.getByRole('article')).toContainText('一起设计采样路线')
    await page.reload()
    await expect(campus).toHaveValue('SIPING')
    await expect(titles).toHaveText([map])
    await page.screenshot({ path: info.outputPath('search-desktop.png'), fullPage: true })
    await page.getByRole('link', { name: '学习交流', exact: true }).click()
    await expect(page.getByRole('status')).toContainText('没有找到符合条件的帖子')
    await expect(titles).toHaveCount(0)
    const boardId = await page.getByLabel('搜索范围').inputValue()
    const cleared = page.waitForRequest((r) => new URL(r.url()).pathname === '/api/v1/posts')
    await page.getByRole('button', { name: '清除筛选' }).click()
    expect(Object.fromEntries(new URL((await cleared).url()).searchParams)).toEqual({
      boardId,
      page: '1',
    })
    await expect(keyword).toHaveValue('')
    await expect(campus).toHaveValue('')
    await expect(page.getByRole('link', { name: study.title, exact: true })).toBeVisible()
  })

  test('手机端跨板块翻页，详情返回保留条件，单独选择校区回到首页', async ({
    page,
    forum,
  }, info) => {
    await page.setViewportSize({ width: 375, height: 812 })
    await login(page)
    // Make the two matching examples span pages, keeping the real database response.
    await page.route('**/api/v1/posts?*', async (route) => {
      const url = new URL(route.request().url())
      if (url.searchParams.has('keyword')) url.searchParams.set('size', '1')
      await route.continue({ url: url.href })
    })
    const keyword = page.getByRole('searchbox')
    const submit = page.getByRole('button', { name: '搜索' })
    await keyword.fill('　 ')
    await submit.click()
    await expect(page.getByRole('alert')).toContainText('不能全为空白')
    const marker = '复习' + crypto.randomUUID().slice(0, 12)
    const { title } = await forum.createPost({
      board: 'study',
      title: '高数期末' + marker,
      campus: 'SIPING',
    })
    const group = await forum.createPost({ title: '数据结构' + marker + '小组招募' })
    await keyword.fill(marker)
    await submit.click()
    await expect(page.locator('article h3')).toHaveText([group.title])
    await page.getByRole('link', { name: '下一页' }).click()

    await expect(page.locator('article h3')).toHaveText([title])
    const results = page.url()
    await page.getByRole('link', { name: title }).click()
    await expect(page.locator('article h2')).toHaveText(title)
    await page.getByRole('link', { name: '返回广场' }).click()
    await expect(page).toHaveURL(results)
    await expect(keyword).toHaveValue(marker)
    await expect(page.locator('article h3')).toHaveText([title])
    await expect(page.getByRole('navigation', { name: '帖子分页' })).toContainText('第 2 / 2 页')
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.screenshot({ path: info.outputPath('search-mobile.png'), fullPage: true })
    await keyword.fill('')
    await page.getByLabel('筛选校区', { exact: true }).selectOption('JIADING')
    await submit.click()
    await expect(page).toHaveURL('/?campus=JIADING')
    await expect(page.getByRole('link', { name: group.title, exact: true })).toBeVisible()
    await expect(page.locator('article .campus').filter({ hasNotText: '嘉定' })).toHaveCount(0)
  })

  test('特殊字符按原文搜索，作者删除后回到空结果，未登录请求被拒绝', async ({ page, forum }) => {
    await login(page)
    const phrase = '报名 50%_! + & # 😀' + crypto.randomUUID()
    const { title, boardId } = await forum.createPost({
      board: 'events',
      title: '周末讲座',
      body: '欢迎' + phrase,
      campus: 'HUBEI',
    })
    await page.getByRole('searchbox').fill(phrase)
    await page.getByLabel('搜索范围').selectOption(String(boardId))
    await page.getByLabel('筛选校区', { exact: true }).selectOption('HUBEI')
    await page.getByRole('button', { name: '搜索' }).click()
    await expect(page.locator('article h3')).toHaveText([title])
    const results = page.url()
    await page.getByRole('link', { name: title }).click()
    page.once('dialog', (dialog) => dialog.accept())
    await page.getByRole('button', { name: '删除帖子' }).click()
    await expect(page).toHaveURL(results)
    await expect(page.getByRole('status')).toContainText('没有找到符合条件的帖子')
    await expect(page.getByRole('searchbox')).toHaveValue(phrase)
    await leaveSession(page)
    expect(
      (
        await page.request.get('/api/v1/posts', { params: { keyword: phrase, campus: 'HUBEI' } })
      ).status(),
    ).toBe(401)
    await page.goto(results)
    await expect(page).toHaveURL(/\/login$/)
  })
})
