import { expect, it } from 'vitest'
import { getAvatarUrl, getDriverAvatarUrl, getAdminAvatarUrl, getAiAvatarUrl, getCampaignBannerUrl } from '../imageCDN'

it('默认图片只使用站内路径，地址不包含用户数据', () => {
  for (const image of [getAvatarUrl, getDriverAvatarUrl, getAdminAvatarUrl, getAiAvatarUrl, getCampaignBannerUrl]) {
    expect(image('private-example')).toMatch(/^\/images\/(avatar-[1-4]|route)\.svg$/)
  }
  expect(new Set(['1', '2', '3', '4'].map(getAvatarUrl)).size).toBe(4)
})
