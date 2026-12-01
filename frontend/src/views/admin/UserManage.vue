<template>
    <div class="console-page admin-polish user-manage-page">
        <ConsolePageHeader title="用户管理" description="查询平台注册用户并管理账号状态" :icon="UserFilled">
            <template #status>
                <div v-if="!loading && !loadError" class="user-summary" aria-label="用户状态摘要">
                    <span><strong>{{ total }}</strong>总用户</span>
                    <span><strong class="is-success">{{ normalCount }}</strong>本页正常</span>
                    <span><strong class="is-danger">{{ bannedCount }}</strong>本页禁用</span>
                </div>
            </template>
        </ConsolePageHeader>

        <!-- 搜索栏 -->
        <el-card class="search-card" shadow="never">
            <div class="search-row">
                <el-input
                    v-model="query.username"
                    aria-label="搜索用户名"
                    placeholder="搜索用户名..."
                    clearable
                    @keyup.enter="handleSearch"
                    class="username-filter"
                >
                    <template #prefix><el-icon><Search /></el-icon></template>
                </el-input>
                <el-input
                    v-model="query.phone"
                    aria-label="搜索手机号"
                    placeholder="搜索手机号..."
                    clearable
                    @keyup.enter="handleSearch"
                    class="phone-filter"
                >
                    <template #prefix><el-icon><Phone /></el-icon></template>
                </el-input>
                <el-select v-model="query.status" placeholder="全部状态" aria-label="筛选用户状态" clearable class="status-filter" @change="handleSearch">
                    <el-option label="正常用户" :value="1" />
                    <el-option label="已禁用" :value="0" />
                </el-select>
                <el-button @click="handleSearch">
                    <el-icon><Search /></el-icon>查询
                </el-button>
                <el-button @click="handleReset">重置</el-button>
            </div>
        </el-card>

        <!-- 用户表格 -->
        <el-card class="table-card" shadow="never">
            <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
            <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="用户列表加载失败" @retry="loadData" />
            <el-table
                v-else
                :data="tableData"
                v-loading="loading"
                row-class-name="table-row"
                header-cell-class-name="table-header-cell"
                style="width: 100%"
            >
                <template #empty>
                    <el-empty description="暂无用户数据" :image-size="120" />
                </template>

                <el-table-column label="用户信息" min-width="200">
                    <template #default="{ row }">
                        <div class="user-cell">
                            <el-avatar
                                :size="44"
                                :src="resolveUrl(row.avatar)"
                                class="user-avatar"
                            >
                                {{ (row.nickname || row.username || '?').charAt(0).toUpperCase() }}
                            </el-avatar>
                            <div class="user-texts">
                                <div class="user-name">{{ row.nickname || row.username }}</div>
                                <div class="user-sub">@{{ row.username }}</div>
                            </div>
                        </div>
                    </template>
                </el-table-column>

                <el-table-column label="联系方式" min-width="160">
                    <template #default="{ row }">
                        <div class="contact-col">
                            <div class="contact-item" v-if="row.phone">
                                <el-icon><Phone /></el-icon> {{ row.phone }}
                            </div>
                            <div class="contact-item muted" v-else>暂无手机号</div>
                            <div class="contact-item" v-if="row.email">
                                <el-icon><Message /></el-icon> {{ row.email }}
                            </div>
                        </div>
                    </template>
                </el-table-column>

                <el-table-column label="角色" width="110" align="center">
                    <template #default="{ row }">
                        <el-tag
                            :type="row.role === 'MERCHANT' ? 'warning' : 'info'"
                            effect="light"
                            round
                        >
                            {{ row.role === 'MERCHANT' ? '商家' : '普通用户' }}
                        </el-tag>
                    </template>
                </el-table-column>

                <el-table-column label="账号状态" width="110" align="center">
                    <template #default="{ row }">
                        <el-tag
                            :type="row.status !== 1 ? 'danger' : 'success'"
                            effect="light"
                            round
                        >
                            {{ row.status !== 1 ? '已禁用' : '正常' }}
                        </el-tag>
                    </template>
                </el-table-column>

                <el-table-column label="注册时间" width="160" align="center">
                    <template #default="{ row }">
                        <span class="time-text">{{ row.createTime }}</span>
                    </template>
                </el-table-column>

                <el-table-column label="操作" width="160" align="center" fixed="right">
                    <template #default="{ row }">
                        <!-- status=1 正常用户 → 显示"禁用"按钮，点击传 0 -->
                        <el-button
                            v-if="row.status === 1"
                            type="danger"
                            plain
                            size="small"
                            :loading="statusChangingId === row.id"
                            :disabled="statusChangingId !== null"
                            @click="handleToggleStatus(row, 0)"
                        >
                            <el-icon><Lock /></el-icon>禁用
                        </el-button>
                        <!-- status≠1 已禁用 → 显示"恢复"按钮，点击传 1 -->
                        <el-button
                            v-else
                            type="success"
                            plain
                            size="small"
                            :loading="statusChangingId === row.id"
                            :disabled="statusChangingId !== null"
                            @click="handleToggleStatus(row, 1)"
                        >
                            <el-icon><Unlock /></el-icon>恢复
                        </el-button>
                    </template>
                </el-table-column>
            </el-table>

            <!-- 分页 -->
            <div class="pagination-wrap" v-if="!loading && !loadError && total > 0">
                <el-pagination
                    v-model:current-page="query.current"
                    v-model:page-size="query.size"
                    :page-sizes="[10, 20, 50]"
                    layout="total, sizes, prev, pager, next, jumper"
                    :total="total"
                    @size-change="handleSizeChange"
                    @current-change="handlePageChange"
                    background
                />
            </div>
        </el-card>
    </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { UserFilled, Search, Phone, Message, Lock, Unlock } from '@element-plus/icons-vue'
import { getAdminUserPage, updateUserStatus } from '@/api/adminUser'
import { useTableQuery } from '@/composables/useTableQuery'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'

const statusChangingId = ref(null)

const {
    query,
    records: tableData,
    total,
    loading,
    loadError,
    loadData,
    handleSearch,
    handleSizeChange,
    handlePageChange,
    reset: handleReset
} = useTableQuery(getAdminUserPage, {
    // status 用 null 表示"全部"，要原样发给后端，所以不做空值裁剪
    filters: { username: '', phone: '', status: null },
    errorMessage: '获取用户列表失败',
    onError: (message) => ElMessage.error(message)
})

const normalCount = computed(() => tableData.value.filter(u => u.status === 1).length)
const bannedCount = computed(() => tableData.value.filter(u => u.status !== 1).length)

const resolveUrl = (url) => {
    if (!url) return ''
    if (url.startsWith('/static/')) return url
    return url
}

const handleToggleStatus = async (row, newStatus) => {
    if (statusChangingId.value !== null) return
    // newStatus: 0=禁用 1=恢复（正常）
    const action = newStatus === 0 ? '禁用' : '恢复'
    const userName = row.nickname || row.username
    try {
        await ElMessageBox.confirm(
            `确定要${action}用户「${userName}」吗？${newStatus === 0 ? '禁用后该用户将无法登录。' : ''}`,
            `${action}用户`,
            {
                type: newStatus === 1 ? 'warning' : 'info',
                customClass: 'admin-polish-dialog',
                confirmButtonText: `确认${action}`,
                cancelButtonText: '取消'
            }
        )
        statusChangingId.value = row.id
        const res = await updateUserStatus(row.id, newStatus)
        ElMessage.success(res.message || `${action}成功`)
        await loadData()
    } catch (error) {
        if (error !== 'cancel') {
            ElMessage.error(error.message || '操作失败')
        }
    } finally {
        statusChangingId.value = null
    }
}
</script>

<style scoped>
.user-manage-page {
    min-height: 100%;
}

.user-summary {
    display: flex;
    align-items: center;
    gap: var(--space-4);
    font-size: 12px;
    color: var(--text-secondary);
}

.user-summary span {
    display: inline-flex;
    align-items: baseline;
    gap: var(--space-1);
}

.user-summary strong {
    color: var(--text-primary);
    font-family: var(--font-display);
    font-size: 18px;
}

.user-summary .is-success { color: var(--text-success); }
.user-summary .is-danger { color: var(--text-danger); }

.username-filter { width: 200px; }
.phone-filter { width: 180px; }
.status-filter { width: 130px; }

.search-card {
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
    margin-bottom: 16px;
}

.search-row {
    display: flex;
    gap: 12px;
    align-items: center;
    flex-wrap: wrap;
}

.table-card {
    min-width: 0;
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
}

:deep(.table-header-cell) {
    background: var(--surface-soft) !important;
    color: var(--text-secondary);
    font-weight: 700;
    border-bottom: 1px solid var(--border-default);
}

:deep(.el-table__row) {
    transition: background 0.2s;
}

:deep(.el-table__row:hover > td) {
    background: var(--surface-hover) !important;
}

.user-cell {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 6px 0;
}

.user-avatar {
    flex-shrink: 0;
    font-weight: 700;
    font-size: 16px;
    background: var(--status-info-soft);
    color: var(--info);
}

.user-texts { display: flex; flex-direction: column; gap: 2px; }
.user-name { font-size: 15px; font-weight: 700; color: var(--text-primary); }
.user-sub  { font-size: 12px; color: var(--text-secondary); }

.contact-col { display: flex; flex-direction: column; gap: 4px; font-size: 13px; }
.contact-item {
    display: flex;
    align-items: center;
    gap: 6px;
    color: var(--text-secondary);
}
.contact-item .el-icon { color: var(--text-secondary); font-size: 14px; }
.muted { color: var(--text-secondary); }

.time-text { font-size: 13px; color: var(--text-secondary); }

.pagination-wrap {
    display: flex;
    justify-content: center;
    padding: 24px 0 8px;
}

@media (max-width: 720px) {
    .user-summary {
        width: 100%;
        justify-content: space-between;
    }

    .search-row {
        align-items: stretch;
        flex-direction: column;
    }

    .username-filter,
    .phone-filter,
    .status-filter,
    .search-row .el-button {
        width: 100%;
    }

    .pagination-wrap {
        justify-content: flex-start;
        overflow-x: auto;
    }
}
</style>
