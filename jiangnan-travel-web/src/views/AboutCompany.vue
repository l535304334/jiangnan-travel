<template>
  <article class="app-page about">
    <header>
      <h1>江南出行</h1>
      <p>城际班线查询和网约车叫车演示</p>
    </header>
    <section class="app-card">
      <h2>城际班线</h2>
      <p>选好出发地和目的地，按票价、耗时或发车时间查找有余票的直达班次。展开查询依据，可以看到哪些线路已售罄。</p>
      <p>推荐结果不会占用座位。请在时刻表里确认预订。</p>
      <router-link to="/bus-line">查询城际班线</router-link>
    </section>
    <section class="app-card">
      <h2>网约车</h2>
      <p>输入上车点和目的地查看预估费用。司机接单后，可在订单中查看行程进度。演示环境的订单不安排实际车辆，也不会扣款。</p>
      <router-link to="/order-list">查看我的订单</router-link>
    </section>
  </article>
</template>

<style scoped>
.about { display: grid; gap: 16px; align-content: start; }
header {
  padding: 24px;
  background: #183a56 url('/images/route.svg') center / cover;
  border-radius: 16px;
  color: white;
}
h1, h2 { margin: 0; }
h1 { font-size: 1.5rem; }
h2 { font-size: 1.1rem; }
p { line-height: 1.75; margin: 10px 0; }
a { color: var(--color-primary); font-weight: 600; }
</style>
