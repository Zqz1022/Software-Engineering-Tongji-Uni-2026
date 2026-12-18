<script setup lang="ts">
import { ref, watch } from 'vue'
import { isNavigationFailure, NavigationFailureType, useRoute, useRouter } from 'vue-router'
import type { Board, CampusItem } from '../../api/client'
import AppIcon from '../../components/AppIcon.vue'
import { hasFilters, readFilters } from './postSearch'

const props = defineProps<{ boards: Board[]; campuses: CampusItem[] }>()
const emit = defineEmits<{ refresh: [] }>()
const route = useRoute()
const router = useRouter()
const keyword = ref('')
const campus = ref('')
const boardId = ref('')
const error = ref('')

// Draft edits must not affect links or requests for the current results.
watch(
  () => route.query,
  (query) => {
    keyword.value = typeof query.keyword === 'string' ? query.keyword.trim() : ''
    campus.value = typeof query.campus === 'string' ? query.campus : ''
    boardId.value = typeof query.boardId === 'string' ? query.boardId : ''
    error.value = ''
  },
  { immediate: true },
)

async function submit() {
  if (!keyword.value && !campus.value) {
    error.value = '请输入关键词或选择校区。'
    return
  }
  const filters = readFilters(
    { keyword: keyword.value || undefined, campus: campus.value || undefined },
    props.campuses,
  )
  if (typeof filters === 'string') {
    error.value = filters
    return
  }
  error.value = ''
  keyword.value = filters.keyword ?? ''
  const failure = await router.push({
    name: 'home',
    query: { boardId: boardId.value || undefined, ...filters },
  })
  if (isNavigationFailure(failure, NavigationFailureType.duplicated)) emit('refresh')
}

function clear() {
  keyword.value = ''
  campus.value = ''
  boardId.value = typeof route.query.boardId === 'string' ? route.query.boardId : ''
  error.value = ''
  if (hasFilters(route.query))
    void router.push({ name: 'home', query: { boardId: route.query.boardId } })
}
</script>

<template>
  <form role="search" aria-label="搜索帖子" @submit.prevent="submit" @input="error = ''">
    <label>
      <AppIcon name="search" />
      <input
        v-model="keyword"
        type="search"
        aria-label="关键词"
        placeholder="搜索标题或正文"
        :aria-invalid="!!error"
        :aria-describedby="error ? 'search-error' : undefined"
      />
    </label>
    <select v-model="boardId" aria-label="搜索范围">
      <option value="">全部板块</option>
      <option v-for="board in boards" :key="board.id" :value="String(board.id)">
        {{ board.name }}
      </option>
    </select>
    <select v-model="campus" aria-label="筛选校区">
      <option value="">全部校区</option>
      <option v-for="item in campuses" :key="item.code" :value="item.code">{{ item.name }}</option>
    </select>
    <button type="submit">搜索</button>
    <button type="button" aria-label="清除筛选" @click="clear">清除</button>
    <p v-if="error" id="search-error" role="alert">{{ error }}</p>
  </form>
</template>

<style scoped>
form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 7.5rem 7.5rem auto auto;
  gap: 0.6rem;
  font-size: 0.92rem;
  margin-bottom: 1rem;
}
label {
  position: relative;
  display: flex;
  align-items: center;
}
.app-icon {
  position: absolute;
  left: 0.85rem;
  color: #607583;
  pointer-events: none;
}
input,
select {
  width: 100%;
  min-width: 0;
  padding: 0.7rem;
  font: inherit;
  color: inherit;
  background: white;
  border: 1px solid #bccdd7;
  border-radius: 9px;
}
input {
  padding-left: 2.6rem;
  height: 100%;
}
button {
  border: 0;
  border-radius: 9px;
  cursor: pointer;
  background: transparent;
  color: var(--el-color-primary);
}
button:hover {
  background: #eaf0f3;
}
button[type='submit'] {
  padding: 0.7rem 1.25rem;
  color: white;
  background: var(--el-color-primary);
  font-weight: 600;
}
button[type='submit']:hover {
  background: #124563;
}
p {
  grid-column: 1 / -1;
  color: #a53630;
  margin: 0;
}
@media (max-width: 900px) {
  form {
    grid-template-columns: repeat(2, minmax(0, 1fr)) auto;
  }
  label {
    grid-column: 1 / 3;
  }
  button[type='submit'] {
    grid-area: 1 / 3;
    padding-inline: 1rem;
  }
}
</style>
