// 只在浏览器内选择预设，用户标识不会进入图片地址。
export function getAvatarUrl(seed = '') {
  let index = 0
  for (const c of String(seed)) index = (index * 31 + c.charCodeAt(0)) % 4
  return `/images/avatar-${index + 1}.svg`
}

export const getDriverAvatarUrl = () => '/images/avatar-2.svg'
export const getAdminAvatarUrl = () => '/images/avatar-3.svg'
export const getAiAvatarUrl = () => '/images/avatar-4.svg'
export const getCampaignBannerUrl = () => '/images/route.svg'
