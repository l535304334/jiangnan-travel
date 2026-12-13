<template>
  <div class="admin-page">
    <div class="admin-page-header">
      <h3>用户管理</h3>
    </div>
    <el-card shadow="never" v-loading="loading">
      <el-table :data="tableData" stripe :border="false" style="width: 100%">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="phone" label="手机号" width="140" />
        <el-table-column prop="nickname" label="昵称" />
        <el-table-column prop="statusText" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="注册时间" width="180" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button
              size="small"
              :type="row.status === 1 ? 'warning' : 'success'"
              @click="toggleStatus(row)"
            >
              {{ row.status === 1 ? '禁用' : '启用' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="admin-pagination-wrap">
        <el-pagination
          v-model:current-page="pageInfo.current"
          v-model:page-size="pageInfo.size"
          :total="pageInfo.total"
          layout="total, prev, pager, next, jumper"
          background
          small
          @current-change="loadData"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElButton, ElCard, ElMessage, ElPagination, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { adminApi } from '@/api/admin'

const loading = ref(false)
const tableData = ref([])
const pageInfo = ref({ current: 1, size: 20, total: 0 })

const statusText = (status) => (status === 1 ? '启用' : status === 2 ? '冻结' : '禁用')

const loadData = async () => {
  loading.value = true
  try {
    const res = await adminApi.users({ page: pageInfo.value.current, size: pageInfo.value.size })
    if (res.code === 200) {
      pageInfo.value.total = res.data.total || 0
      tableData.value = (res.data?.records || []).map(item => ({
        ...item,
        statusText: statusText(item.status)
      }))
    }
  } catch (e) {
    ElMessage.error('用户数据加载失败')
  } finally {
    loading.value = false
  }
}

const toggleStatus = async (row) => {
  const nextStatus = row.status === 1 ? 0 : 1
  try {
    await adminApi.updateUserStatus(row.id, nextStatus)
    row.status = nextStatus
    row.statusText = statusText(nextStatus)
    ElMessage.success('状态已更新')
  } catch (e) {
    ElMessage.error('状态更新失败')
  }
}

onMounted(loadData)
</script>

<style scoped>
</style>
