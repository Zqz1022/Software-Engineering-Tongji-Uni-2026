import { mount } from '@vue/test-utils'
import { expect, it } from 'vitest'
import UserAvatar from './UserAvatar.vue'

it('falls back on a broken image and tries again after the URL changes', async () => {
  const wrapper = mount(UserAvatar, { props: { src: '/broken.png' } })
  await wrapper.get('img').trigger('error')
  expect(wrapper.find('img').exists()).toBe(false)
  expect(wrapper.get('[role="img"]').attributes('aria-label')).toContain('默认')
  await wrapper.setProps({ src: '/new.png' })
  expect(wrapper.get('img').attributes('src')).toBe('/new.png')
  wrapper.unmount()
})
