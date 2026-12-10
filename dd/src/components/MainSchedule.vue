<template>
  <div class="schedule-page">
    <el-card class="basic-card" shadow="never">
      <el-form :model="form" label-width="auto" class="basic-form">
        <!-- 2026-12-01 单头查询条件（订单号/序号/品号/品名/业务员/订单日期/交货日期/补货策略/虚拟件）已移到左表表头，
             此处只保留隐藏的企业代码/营运据点（供各接口使用），可见区域只留按钮行 -->
        <div style="display: none;">
          <el-input v-model="form.enterpriseCode" />
          <el-input v-model="form.site" clearable />
        </div>
        <el-row>
          <el-col :span="24">
            <div class="form-btn-row">
              <span class="op-btns">
                <!-- 2026-12-07：按用户要求移除「批量展开处理」按钮；批量展开入口由「批处理提交」+「批处理进度」替代。
                     原 batchExpand 方法暂留但无 UI 入口，避免误删影响后续复用/回滚。 -->
                <input
                  ref="openingFileRef"
                  type="file"
                  accept=".xlsx,.xls"
                  style="display: none"
                  @change="onOpeningFileChange"
                />
                <!-- 2026-12-02 主计划排程批处理：提交后整段流程在后端异步执行，前端只轮询进度/可终止 -->
                <el-button size="small" type="primary" plain :loading="batchSubmitting" v-if="canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="onSubmitBatchProcess"
                  style="height: 20px; padding: 0 10px; font-size: 13px;">批处理提交</el-button>
                <!-- 2026-12-07 后台进度按钮统一带实时进度条：与销售预测「后台进度」同款（按钮内嵌进度条+百分比），
                     percent/status 来自批处理轮询，提交中额外显示旋转标记，避免看起来像没响应 -->
                <ProgressButton label="批处理进度" :percent="batchTaskDialog.percent" :status="batchTaskDialog.status"
                  :loading="batchSubmitting" @click="batchTaskDialog.visible = true" />
                <el-button color="#a0cfff" size="small" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="onMoveToRight">&gt;</el-button>
                <!-- 2026-12-05：<移除 按钮移到右表工具栏「保存」后面，单头不再放（避免与左表勾选操作距离过远） -->
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="togglePlan">{{ planCollapsed ? '显示主计划' : '隐藏主计划' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleUnfinished">{{ unfinishedCollapsed ? '显示订单' : '隐藏订单' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleMiddle">{{ middleCollapsed ? '显示BOM' : '隐藏BOM' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleRight">{{ rightCollapsed ? '显示排程' : '隐藏排程' }}</el-button>
              </span>
              <!-- 2026-11-26：JSON 调试框缩到最小（宽2px×高3px），原为宽30px/rows=2；v-model 逻辑保留 -->
              <el-input
                v-model="woBindJson"
                type="textarea"
                readonly
                :rows="1"
                class="wo-bind-json"
                style="flex: 0 0 2px; width: 2px; height: 3px;"
                placeholder="工单绑定 JSON（/querySchedulableWorkOrders）"
              />
            </div>
          </el-col>
        </el-row>
      </el-form>
    </el-card>

    <el-card class="tree-card" shadow="never">
      <div class="tables-wrap" ref="tablesWrapRef">
        <!-- 折叠态：最左侧窄条，点击展开 -->
        <div v-if="unfinishedCollapsed" class="collapsed-strip" @click="toggleUnfinished" title="展开未交订单">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">未交订单</span>
        </div>
        <!-- 最左侧：未出货订单明细表（/queryUnfinishedOrders） -->
        <div v-show="!unfinishedCollapsed" class="unfinished-panel" :style="unfinishedPanelStyle" @contextmenu="onTableContextMenu">
          <!-- 2026-12-01 主计划查询条件(订单号/品号/排程日期/成本中心/生产部门)从主计划单头移到左表表头；
               左表宽 420px 一行放不下，条件拆两行，加上原有 订单/备单/期初 行共三行 -->
          <div class="unfinished-toolbar">
            <div class="left-toolbar-row">
              <el-radio-group v-model="orderSource" size="small" @change="loadBomTree">
                <el-radio-button value="order">订单</el-radio-button>
                <el-radio-button value="backup">备单</el-radio-button>
                <el-radio-button value="opening">期初</el-radio-button>
              </el-radio-group>
              <!-- 2026-11-28 生产部门查询条件从单头移到左表（订单表）表头：过滤订单/备单/期初三个来源共用的生产部门(imae035/ooefl001) -->
              <el-select v-model="form.prodDept" clearable filterable placeholder="生产部门" size="small" style="width: 120px;">
                <el-option v-for="d in deptOptions" :key="d.code" :label="`${d.code} ${d.name}`" :value="d.code" />
              </el-select>
              <el-button
                v-if="orderSource === 'opening'"
                size="small" icon="Upload" :loading="importingOpening"
                @click="openingFileRef?.click()"
                style="height: 20px; padding: 0 8px; font-size: 12px;"
              >导入</el-button>
              <el-button type="primary" size="small" icon="Search" v-if="canFunc(MODULE.MAIN_SCHEDULE, FUNC.QUERY)" @click="loadBomTree"
                style="height: 20px; padding: 0 8px; font-size: 12px;">查询订单</el-button>
            </div>
            <!-- 2026-12-01 单头原来的查询条件移到左表表头（仍作用于左表订单/备单/期初查询 loadBomTree） -->
            <div class="left-toolbar-row">
              <el-input v-model="form.customerOrderNo" size="small" clearable placeholder="订单号" style="width: 105px;" @keyup.enter="loadBomTree" />
              <el-input v-model="form.orderSeq" size="small" clearable placeholder="订单序号" style="width: 62px;" />
              <el-input v-model="form.itemNo" size="small" clearable placeholder="品号" style="width: 90px;" @keyup.enter="loadBomTree" />
              <el-input v-model="form.productName" size="small" clearable placeholder="品名" style="width: 90px;" />
            </div>
            <div class="left-toolbar-row">
              <el-input v-model="form.salesman" size="small" clearable placeholder="业务员" style="width: 90px;" />
              <el-date-picker v-model="form.orderDateStart" type="date" size="small" placeholder="订单起" value-format="YYYY-MM-DD" style="width: 92px;" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.orderDateEnd" type="date" size="small" placeholder="订单止" value-format="YYYY-MM-DD" style="width: 92px;" />
            </div>
            <div class="left-toolbar-row">
              <el-date-picker v-model="form.deliveryDateStart" type="date" size="small" placeholder="交货起" value-format="YYYY-MM-DD" style="width: 92px;" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.deliveryDateEnd" type="date" size="small" placeholder="交货止" value-format="YYYY-MM-DD" style="width: 92px;" />
              <el-select v-model="form.replenishStrategy" multiple collapse-tags clearable size="small" placeholder="补货策略" style="width: 100px;">
                <el-option label="采购件" value="1" /><el-option label="自制件" value="2" /><el-option label="委外件" value="3" />
              </el-select>
              <el-checkbox v-model="form.hidePhantom" style="font-size: 11px;">虚拟件</el-checkbox>
            </div>
          </div>
          <el-table
            ref="unfinishedTableRef"
            :data="pagedUnfinishedList"
            border
            :height="unfinishedTableHeight"
            highlight-current-row
            :row-class-name="unfinishedRowClassName"
            v-loading="unfinishedLoading"
            @sort-change="onUnfinishedSortChange"
            @row-contextmenu="onRowContextMenu"
            @row-click="onUnfinishedRowClick"
          >
            <el-table-column width="30" align="center">
              <template #header>
                <el-checkbox :model-value="allUnfinishedChecked" @change="onToggleAllUnfinished" />
              </template>
              <template #default="{ row }">
                <el-checkbox
                  :model-value="unfinishedCheckedIds.has(unfinishedRowKey(row))"
                  @change="(val) => onToggleUnfinishedRow(row, val)"
                  @click.stop
                />
              </template>
            </el-table-column>
            <el-table-column prop="xmdddocno" label="订单号" width="120" sortable="custom" show-overflow-tooltip />
            <el-table-column prop="xmddseq" label="订单序号" width="50" align="center" sortable="custom" />
            <el-table-column prop="xmdd001" label="品号" width="100" sortable="custom" show-overflow-tooltip />
            <el-table-column prop="gzcbl004" label="补货策略" width="40" align="center" sortable="custom" :formatter="formatMakeType" />
            <el-table-column prop="proddept" label="成本中心" width="80" sortable="custom" show-overflow-tooltip />
            <el-table-column prop="imaal003" label="品名" width="160" sortable="custom" show-overflow-tooltip />
            <el-table-column prop="xmdd006" label="订单量" width="70" align="right" sortable="custom" :formatter="formatQty" />
            <el-table-column prop="xmdd014" label="已出货量" width="70" align="right" sortable="custom" :formatter="formatQty" />
            <el-table-column prop="undqty" label="未交量" width="70" align="right" sortable="custom" :formatter="formatQty" />
            <el-table-column prop="xmdd011" label="订单交期" width="80" sortable="custom" :formatter="formatDate" />
            <el-table-column prop="customerName" label="客户" width="80" sortable="custom" show-overflow-tooltip />
            <el-table-column prop="ooag011" label="业务员" width="50" sortable="custom" show-overflow-tooltip />
            <el-table-column prop="wgrkqty" label="工单入库量" width="80" align="right" sortable="custom" :formatter="formatQty" />
            <el-table-column prop="wwrkqty" label="工单未入量" width="80" align="right" sortable="custom" :formatter="formatQty" />
            <el-table-column prop="xmdadocdt" label="开单日期" width="80" sortable="custom" :formatter="formatDate" />
            <el-table-column prop="xmdaud002" label="送签日期" width="80" sortable="custom" :formatter="formatDate" />
            <el-table-column prop="xmdacnfdt" label="审核日期" width="80" sortable="custom" :formatter="formatDate" />
          </el-table>
          <!-- 左表分页：默认每页 50 行；勾选/批量展开基于全量数据，翻页不丢勾选 -->
          <div class="unfinished-pagination">
            <el-pagination
              v-model:current-page="unfinishedPage"
              :page-size="unfinishedPageSize"
              :total="unfinishedList.length"
              layout="total, prev, pager, next"
              :pager-count="5"
              background
              @current-change="onUnfinishedPageChange"
            />
          </div>
        </div>
        <div v-if="!unfinishedCollapsed && !planCollapsed" class="splitter" @mousedown="startDragUnfinished"></div>
        <!-- 折叠态：主计划排程档窄条，点击展开 -->
        <div v-if="planCollapsed" class="collapsed-strip" @click="togglePlan" title="展开主计划排程档">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">主计划</span>
        </div>
        <!-- 主计划排程档（sfaguc_t）：位于未交订单与 BOM 展开表之间，可直接增删改查 -->
        <div v-show="!planCollapsed" class="plan-panel" :style="planPanelStyle" @contextmenu="onTableContextMenu">
          <!-- 2026-12-01 主计划表头分两行：第一行查询条件、第二行功能按钮（查询条件属于主计划，不放左表） -->
          <div class="plan-toolbar">
            <div class="plan-toolbar-row">
              <el-select class="plan-doc-select" v-model="planQuery.docNo" size="small" clearable filterable allow-create default-first-option placeholder="订单号" style="width: 180px;" :loading="planOrderOptionsLoading" @keyup.enter="onQueryPlan" />
              <el-input v-model="planQuery.itemNo" size="small" clearable placeholder="品号" style="width: 150px;" @keyup.enter="onQueryPlan" />
              <div class="plan-date-wrap"><el-date-picker v-model="planQuery.planDateRange" type="daterange" size="small" value-format="YYYY-MM-DD" range-separator="~" start-placeholder="排程起" end-placeholder="排程止" style="width: 230px;" /></div>
              <el-select v-model="planQuery.costCenter" size="small" clearable filterable placeholder="成本中心" style="width: 100px;">
                <el-option v-for="o in planCostCenterOptions" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
              <el-select v-model="planQuery.prodDept" size="small" clearable filterable placeholder="生产部门" style="width: 100px;">
                <el-option v-for="o in planProdDeptOptions" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
              <el-button size="small" type="primary" style="height: 20px; padding: 0 8px; font-size: 12px;" @click="onQueryPlan">查询</el-button>
            </div>
            <div class="plan-toolbar-row">
              <!-- 2026-11-25：整表编辑模式开关。只读(planEditable=false)时新增/删除/保存/从订单获取全禁用、
                   字段不可改、复选框不可选；点「编辑」进入编辑模式才开放。已保存行主键始终锁死，
                   避免改主键让后端 insert 新行+旧行残留。 -->
              <el-button v-if="!planEditable" size="small" type="warning" plain style="height: 20px; padding: 0 8px; font-size: 12px;" :disabled="!canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="onEnterPlanEdit">编辑</el-button>
              <el-button v-else size="small" type="info" plain style="height: 20px; padding: 0 8px; font-size: 12px;" @click="onExitPlanEdit">退出编辑</el-button>
              <el-button size="small" type="primary" plain style="height: 20px; padding: 0 8px; font-size: 12px;" :disabled="!planEditable || !canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="onAddPlanRow">新增</el-button>
              <el-button size="small" type="danger" plain style="height: 20px; padding: 0 8px; font-size: 12px;" :disabled="!planEditable || !planSelectedRows.length || !canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="onDeletePlanRows">删除</el-button>
              <el-button size="small" type="success" plain style="height: 20px; padding: 0 8px; font-size: 12px;" :disabled="!planEditable || !canFunc(MODULE.MAIN_SCHEDULE, FUNC.SAVE)" @click="onSavePlan">保存主计划</el-button>
              <!-- 2026-11-25：从左侧未交订单表勾选行加入主计划（原主工具栏「加入主计划」按钮移到这里） -->
              <el-button color="#79bbff" size="small" style="height: 20px; padding: 0 8px; font-size: 12px; color: #fff;" :disabled="!planEditable || !canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="onAddSelectedOrdersToPlan">从订单获取</el-button>
              <!-- 2026-11-26：导出模板(读操作，只读可用) / 导入(写操作，需先点「编辑」)。导入只写表格，落库仍需点保存 -->
              <el-button size="small" plain style="height: 20px; padding: 0 8px; font-size: 12px;" @click="onExportPlanExcel">导出EXCEL模板</el-button>
              <input ref="planExcelFileRef" type="file" accept=".xlsx,.xls" style="display: none" @change="onPlanExcelFileChange" />
              <el-button size="small" plain style="height: 20px; padding: 0 8px; font-size: 12px;" :loading="importingPlanExcel" :disabled="!planEditable || !canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)" @click="planExcelFileRef?.click()">导入EXCEL</el-button>
              <!-- 2026-12-01 表头筛选可视化：本地保存的筛选条件会让整表看起来「查不到」，这里显式提示并可一键清除 -->
            <el-button v-if="planHdr.filterCount" size="small" type="warning" plain style="height: 20px; padding: 0 8px; font-size: 12px;" @click="planHdr.clearAllFilters(); Object.keys(hdrValueSearch).forEach(k => (hdrValueSearch[k] = ''))">清除表头筛选({{ planHdr.filterCount }})</el-button>
            <!-- 2026-12-01 主计划勾选后显示已选记录数：只在有勾选行时出现 -->
            <span v-if="planSelectedRows.length" class="plan-selected-count">已选 {{ planSelectedRows.length }} 条</span>
            <span class="plan-tip">{{ planEditable ? '编辑中：改后请保存，或退出编辑放弃修改' : '只读：点「编辑」后可新增/修改/删除' }}</span>
            </div>
          </div>
          <el-table
            ref="planTableRef"
            :data="pagedPlanList"
            :row-key="planRowKey"
            border
            :height="planTableHeight"
            highlight-current-row
            v-loading="planLoading"
            @selection-change="onPlanSelectionChange"
            @row-dblclick="onPlanRowClick"
            @header-dragend="planHdr.onResize"
            @keydown.capture="onPlanTableKeydown"
            @mousedown.capture="onPlanCellMouseDown"
            @dblclick.capture="onPlanCellDblClick"
          >
            <!-- 只读时禁止勾选（勾选只服务于删除/批量展开等写操作）。
                 不设 reserve-selection：避免退出编辑/重查后旧勾选被保留，只读期仍显示已选。 -->
            <el-table-column type="selection" width="26" align="center" :selectable="isPlanSelectable" />
            <!-- 2026-12-01 数据驱动列：顺序/显隐/冻结/列宽/排序/筛选由 useTableHeaderPrefs 管理并按用户本地持久化 -->
            <el-table-column
              v-for="col in planHdr.visibleCols.value"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              :width="col.width"
              :align="col.align || ''"
              :fixed="col.fixed"
              :show-overflow-tooltip="col.showOverflow !== false"
            >
              <template #header>
                <span class="hdr-inner" @contextmenu.prevent="planHdr.openMenu">
                  <span class="hdr-label" :class="{ 'plan-req': col.required }">
                    <span class="hdr-label-text" :data-colkey="col.key">{{ col.label }}</span><span v-if="col.required" class="plan-req"> *</span>
                  </span>
                  <!-- 2026-12-01 Excel 式：表头只显示一个三角箭头，点开后同时提供排序与值勾选筛选 -->
                  <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                    <template #reference>
                      <span class="hdr-auto hdr-auto-plan" :class="{ 'is-active': planHdr.hasFilterVal(planHdr.filters[col.key]) || planHdr.sortState.prop === col.key }" title="排序和筛选">▾</span>
                    </template>
                    <div class="hdr-auto-body">
                      <div class="hdr-auto-actions">
                        <el-button link size="small" @click="planHdr.setSort(col.key, 'asc')">↑ 升序</el-button>
                        <el-button link size="small" @click="planHdr.setSort(col.key, 'desc')">↓ 降序</el-button>
                        <el-button link size="small" @click="planHdr.setSort(col.key, '')">取消排序</el-button>
                      </div>
                      <div class="hdr-auto-sep"></div>
                      <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                      <!-- 搜索值同时作为文本筛选直接作用于表格（包含匹配），不再只是缩小候选值列表 -->
                      <el-input :model-value="hdrValueSearch[col.key]" size="small" clearable placeholder="搜索值"
                        @input="v => { hdrValueSearch[col.key] = v; planHdr.setSearchFilter(col.key, v) }" />
                      <div class="hdr-auto-checks">
                        <el-checkbox
                          :model-value="(planHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).length > 0) && planHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).every(v => (planHdr.filters[col.key].vals || []).includes(v))"
                          @change="v => planHdr.setAllValues(col.key, planHdr.distinctValues(col.key).filter(x => x.includes(hdrValueSearch[col.key] || '')), v)"
                        >全选</el-checkbox>
                        <el-checkbox v-for="v in planHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || ''))" :key="v"
                          :model-value="(planHdr.filters[col.key].vals || []).includes(v)"
                          @change="c => planHdr.toggleValue(col.key, v, c)">{{ v }}</el-checkbox>
                      </div>
                      <div class="hdr-auto-foot"><el-button size="small" @click="planHdr.clearFilter(col.key); hdrValueSearch[col.key] = ''">清除筛选</el-button></div>
                    </div>
                  </el-popover>
                </span>
              </template>
              <template #default="{ row, $index }">
                <el-input v-if="col.key === 'sfagucseq'" :model-value="String(row.sfagucseq ?? '').trim() || String($index + 1)" @input="val => (row.sfagucseq = val)" size="small" :disabled="!canEditPlanRow(row)" style="width: 100%" />
                <el-input v-else-if="col.key === 'sfaguc016'" v-model="row.sfaguc016" size="small" :disabled="!canEditPlanRow(row)" style="width: 100%" @change="onPlanCostCenterChange(row)" />
                <el-select v-else-if="col.key === 'sfaguc015'" v-model="row.sfaguc015" size="small" filterable clearable :disabled="!canEditPlanRow(row)" :loading="row._lineLoading" style="width: 100%" @visible-change="(v) => v && loadPlanLineOptions(row)">
                  <el-option v-for="opt in (row._lineOptions || [])" :key="opt.value" :label="opt.label" :value="opt.value" />
                </el-select>
                <el-input-number v-else-if="col.key === 'sfaguc017'" v-model="row.sfaguc017" size="small" :min="1" :controls="false" :disabled="!canEditPlanRow(row)" style="width: 100%" />
                <el-input v-else-if="col.key === 'sfaguc002' && row._saved" v-model="row.sfaguc002" size="small" disabled style="width: 100%" />
                <!-- 2026-12-01 显示值只放订单号；组合值(订单号||序||品号)仅作 option 的 value 用于选中回填 -->
                <el-select v-else-if="col.key === 'sfaguc002'" :model-value="row.sfaguc002" size="small" filterable allow-create default-first-option :loading="planOrderOptionsLoading" style="width: 100%" @change="(v) => onPlanRowOrderPick(row, v)">
                  <el-option v-for="o in planRowOrderPickOptions(row)" :key="o.value" :label="o.label" :value="o.value">
                    <div class="plan-order-opt">
                      <span class="po-doc" :title="o.docNo">{{ o.docNo }}</span><span class="po-seq">{{ o.seq }}</span>
                      <span class="po-item" :title="o.itemNo">{{ o.itemNo }}</span><span class="po-name" :title="o.itemName">{{ o.itemName }}</span>
                      <span class="po-qty">未交 {{ o.undqty }}</span><span class="po-date">{{ o.dueDate }}</span>
                      <span class="po-cust" :title="o.customer">{{ o.customer }}</span><span class="po-sal">{{ o.salesman }}</span>
                      <span class="po-dept" :title="o.proddept">{{ o.proddept }}</span>
                    </div>
                  </el-option>
                </el-select>
                <el-input v-else-if="col.key === 'sfaguc005'" v-model="row.sfaguc005" size="small" :disabled="!!row._saved" style="width: 100%" />
                <el-input v-else-if="col.key === 'sfaguc006' && row._saved" v-model="row.sfaguc006" size="small" disabled style="width: 100%" />
                <!-- 2026-12-01 品号下拉：与订单号下拉同源、同展示内容，以品号为维度；选中后整行回填（含订单号/序号） -->
                <el-select v-else-if="col.key === 'sfaguc006'" :model-value="row.sfaguc006" size="small" filterable allow-create default-first-option
                  :loading="planOrderOptionsLoading" style="width: 100%" @change="(v) => onPlanRowItemPick(row, v)">
                  <el-option v-for="o in planRowItemPickOptions(row)" :key="o.value" :label="o.label" :value="o.value">
                    <div class="plan-order-opt">
                      <span class="po-doc" :title="o.docNo">{{ o.docNo }}</span><span class="po-seq">{{ o.seq }}</span>
                      <span class="po-item" :title="o.itemNo">{{ o.itemNo }}</span><span class="po-name" :title="o.itemName">{{ o.itemName }}</span>
                      <span class="po-qty">未交 {{ o.undqty }}</span><span class="po-date">{{ o.dueDate }}</span>
                      <span class="po-cust" :title="o.customer">{{ o.customer }}</span><span class="po-sal">{{ o.salesman }}</span>
                      <span class="po-dept" :title="o.proddept">{{ o.proddept }}</span>
                    </div>
                  </el-option>
                </el-select>
                <el-date-picker v-else-if="['sfaguc009', 'sfaguc010', 'sfaguc011', 'sfaguc013'].includes(col.key)" v-model="row[col.key]" type="date" value-format="YYYY-MM-DD" size="small" :disabled="!canEditPlanRow(row)" style="width: 100%" />
                <el-input v-else-if="['sfaguc003', 'sfaguc004', 'sfaguc007', 'sfaguc008', 'sfaguc012'].includes(col.key)" v-model="row[col.key]" size="small" :disabled="!canEditPlanRow(row)" style="width: 100%" />
                <span v-else>{{ row[col.key] ?? '' }}</span>
              </template>
            </el-table-column>
          </el-table>
          <div class="plan-pagination">
            <el-pagination
              v-model:current-page="planPage"
              :page-size="planPageSize"
              :total="planDisplayList.length"
              layout="total, prev, pager, next"
              :pager-count="5"
              background
              @current-change="(p) => { planPage = p }"
            />
          </div>
        </div>
        <div v-if="!planCollapsed && !middleCollapsed" class="splitter" @mousedown="startDragPlan"></div>
        <!-- 2026-12-01 用户要求：中间 BOM 工单表默认完全不显示（连折叠窄条也不出现），只通过工具栏「显示BOM」按钮展开 -->
        <div v-show="!middleCollapsed" class="left-panel" :style="leftPanelStyle" @contextmenu="onTableContextMenu">
          <el-table
            ref="tableRef"
            :key="(expandAll ? 'expand' : 'collapse') + (treeMode ? '-tree' : '-flat')"
            :data="displayData"
            row-key="id"
            border
            :height="tableHeight"
            :default-expand-all="expandAll"
            highlight-current-row
            :tree-props="treeMode ? { children: 'children' } : {}"
            :cell-class-name="leftCellClassName"
            :row-class-name="bomRowClassName"
            @current-change="onBomCurrentChange"
            v-loading="treeLoading"
            @row-contextmenu="onRowContextMenu"
          >
            <!-- BOM 行作为树形目录列(带展开箭头与缩进),约 35 字符宽 -->
            <el-table-column label="BOM 行" fixed="left" :width="bomColWidth" label-class-name="bom-head-cell">
              <template #header>
                <!-- 两个图标按钮水平居中 -->
                <div style="display: flex; justify-content: center; align-items: center; gap: 6px;">
                <!-- 只保留图标，功能说明用 title 悬浮提示 -->
                <el-button size="small" :title="expandAll ? '全部收起' : '全部展开'" @click="toggleExpand">
                  <el-icon :size="14" style="vertical-align: middle;">
                    <Expand v-if="!expandAll" />
                    <Fold v-else />
                  </el-icon>
                </el-button>
                <el-button size="small" :title="treeMode ? '平铺显示' : '按树型目录展开'" @click="toggleTreeMode">
                  <el-icon :size="14" style="vertical-align: middle;">
                    <List v-if="treeMode" />
                    <Share v-else />
                  </el-icon>
                </el-button>
                </div>
              </template>
              <template #default="{ row }">
                <!-- 顶层主件（level === 1）显示主件品号 bmba001；其余层级显示元件品号 bmba003 -->
                <span class="item-no">{{ (row.level === 1 ? row.bmba001 : row.bmba003) || '-' }}</span>
                <span v-if="row.bmba009" class="item-sep">/</span>
                <span class="item-seq" v-if="row.bmba009">{{ row.bmba009 }}</span>
                <span v-if="row.bmba010" class="item-sep">/</span>
                <span class="item-unit" v-if="row.bmba010">{{ row.bmba010 }}</span>
              </template>
            </el-table-column>
            <!-- 层级放在 BOM 行之后、订单号之前 -->
            <el-table-column prop="level" label="层级" width="35" align="center" fixed="left" />
            <!-- 自定义勾选列（第 3 列）：每行独立勾选，不随树形级联 -->
            <el-table-column width="20" align="center" fixed="left">
              <template #header>
                <el-checkbox
                  :model-value="allLeftChecked"
                  :indeterminate="someLeftChecked && !allLeftChecked"
                  @change="onToggleAllLeft"
                />
              </template>
              <template #default="{ row }">
                <el-checkbox
                  :model-value="leftCheckedIds.has(row.id)"
                  @change="(val) => onToggleLeftRow(row, val)"
                />
              </template>
            </el-table-column>
            <!-- 行号：按展开顺序从 1 依次递增 -->
            <el-table-column label="行号" width="30" align="center" fixed="left">
              <template #default="{ row }">{{ rowNoOf(row) }}</template>
            </el-table-column>
            <el-table-column prop="ooefl003" label="成本中心名称" width="100" sortable show-overflow-tooltip fixed="left" />
            <el-table-column prop="imaal003" label="品名" width="160" show-overflow-tooltip />
            <el-table-column prop="imaal004" label="规格" width="120" show-overflow-tooltip />
            <!-- 订单号 / 订单序号 为普通列,不参与树形;订单号约 20 字符宽,订单序号约 5 字符宽 -->
            <el-table-column prop="订单号" label="订单号" width="120" />
            <el-table-column prop="订单序号" label="序号" width="40" align="center" />
        <el-table-column prop="BOM用量" label="BOM量" width="60" align="right" :formatter="formatQty" />
        <el-table-column prop="实际用量" label="实际量" width="60" align="right" :formatter="formatQty" />
        <el-table-column prop="订单需求用量" label="订单需求量" width="70" align="right" :formatter="formatQty" />
        <!-- 以下为 /queryOrderBom 直接返回的工单字段（来源：sfaa_t），后端在每个 BOM 节点上带出 -->
        <el-table-column prop="sfaadocno" label="工单号" width="140" />
        <el-table-column prop="imaf013" label="补货策略" width="80" align="center" :formatter="formatMakeType" />
        <el-table-column prop="sfaa068" label="成本中心" width="60" />
        <el-table-column prop="xmdd011" label="出货日期" width="120" />
        <el-table-column prop="sfaa019" label="预计开工日期" width="150">
          <template #default="{ row }">
            <el-date-picker
              v-if="row.sfaadocno"
              v-model="row.sfaa019"
              type="date"
              placeholder="选择日期"
              value-format="YYYY-MM-DD"
              :disabled="isClosed(row)"
              style="width: 130px"
            />
          </template>
        </el-table-column>
        <el-table-column prop="sfaa020" label="预计完工日期" width="150">
          <template #default="{ row }">
            <el-date-picker
              v-if="row.sfaadocno"
              v-model="row.sfaa020"
              type="date"
              placeholder="选择日期"
              value-format="YYYY-MM-DD"
              :disabled="isClosed(row)"
              style="width: 130px"
            />
          </template>
        </el-table-column>
        <el-table-column prop="sfaa012" label="生产数量" width="100" align="right" />
        <el-table-column prop="sfaa049" label="已发料套数" width="100" align="right" />
        <el-table-column prop="sfaa050" label="入库数量" width="100" align="right" />
        <el-table-column prop="sfaastus" label="状态码" width="80" align="center" :formatter="formatStatus" />
        <el-table-column prop="upph" label="UPPH" width="80" align="right" />
        <!-- 动态日期列：每行根据自身预计开工~预计完工展开为多列，文本框可编辑（蓝色背景） -->
        <el-table-column
          v-for="date in bomDateColumns"
          :key="date"
          :label="formatDateColLabel(date)"
          min-width="78"
          align="center"
        >
          <template #header>
            <div class="date-col-header">
              <div class="date-col-date">{{ formatDateColLabel(date) }}</div>
              <div class="date-col-week">{{ weekdayOf(date) }}</div>
            </div>
          </template>
          <template #default="{ row }">
            <el-input
              v-if="isBomInDateRange(row, date)"
              :model-value="getBomDateValue(row, date)"
              size="small"
              class="daily-input center-input bom-date-cell"
              :disabled="isClosed(row)"
              @update:model-value="setBomDateValue(row, date, $event)"
            />
          </template>
        </el-table-column>
          </el-table>
        </div>
        <div v-if="!middleCollapsed && !rightCollapsed" class="splitter" @mousedown="startDrag"></div>
        <!-- 2026-12-01 仅主计划+右表可见（BOM 隐藏）时也要能拖两表之间的分隔线 -->
        <div v-if="middleCollapsed && !planCollapsed && !rightCollapsed" class="splitter" @mousedown="startDragPlan"></div>
        <div v-show="!rightCollapsed" class="right-panel" @contextmenu="onTableContextMenu">
          <!-- 2026-11-26：保存按钮从勾选列 header（46px 内与 checkbox 挤在一起不可见）移到右表上方独立工具栏 -->
          <div class="right-toolbar">
            <el-tooltip content="保存排程明细" placement="top">
              <el-button
                v-if="canFunc(MODULE.MAIN_SCHEDULE, FUNC.SAVE)"
                type="success"
                size="small"
                style="height: 20px; padding: 0 10px; font-size: 12px;"
                @click="onSaveSchedule"
              >保存</el-button>
            </el-tooltip>
            <!-- 2026-12-05：<移除 从单头移到这里（保存按钮后面），操作右表勾选行更顺手 -->
            <el-tooltip content="移除右表勾选的排程明细（保存时真正删除）" placement="top">
              <el-button
                color="#f0d2a0"
                size="small"
                style="height: 20px; padding: 0 10px; font-size: 12px; color: #fff;"
                v-if="canFunc(MODULE.MAIN_SCHEDULE, FUNC.EDIT)"
                @click="onMoveToLeft"
              >&lt;移除</el-button>
            </el-tooltip>
            <!-- 2026-11-26 按 BOM 层级自上而下调整预计开工/完工日期（库存跳过），调整后自动保存 -->
            <el-tooltip content="按BOM层级自上而下调整工单日期，库存工单跳过，调整后自动保存" placement="top">
              <el-button
                v-if="canFunc(MODULE.MAIN_SCHEDULE, FUNC.SAVE)"
                type="primary"
                plain
                size="small"
                style="height: 20px; padding: 0 10px; font-size: 12px;"
                @click="onAutoAdjustDates"
              >自动调整适配生产日期</el-button>
            </el-tooltip>
            <!-- 2026-11-27 右表导出 / 导入 Excel：导出当前排程明细，导入按 工单号+品号 匹配更新 -->
            <el-button size="small" plain style="height: 20px; padding: 0 10px; font-size: 12px;" @click="onExportRightExcel">导出EXCEL</el-button>
            <input ref="rightExcelFileRef" type="file" accept=".xlsx,.xls" style="display: none" @change="onRightExcelFileChange" />
            <el-button size="small" plain style="height: 20px; padding: 0 10px; font-size: 12px;" :loading="importingRightExcel" @click="rightExcelFileRef?.click()">导入EXCEL</el-button>
          </div>
          <!-- 2026-11-26 右表查询条件：订单号/序号/品号/成本中心编号/成本中心名称，本地过滤当前右表数据 -->
          <div class="right-filter-bar">
            <el-input v-model="rightFilter.docNo" size="small" clearable placeholder="订单号" style="width: 150px;" @keyup.enter="applyRightFilter" />
            <el-input v-model="rightFilter.docSeq" size="small" clearable placeholder="订单序号" style="width: 75px;" @keyup.enter="applyRightFilter" />
            <el-input v-model="rightFilter.itemNo" size="small" clearable placeholder="品号" style="width: 110px;" @keyup.enter="applyRightFilter" />
            <el-input v-model="rightFilter.costCenter" size="small" clearable placeholder="成本中心编号" style="width: 105px;" @keyup.enter="applyRightFilter" />
            <el-input v-model="rightFilter.costCenterName" size="small" clearable placeholder="成本中心名称" style="width: 110px;" @keyup.enter="applyRightFilter" />
            <el-button size="small" type="primary" style="height: 20px; padding: 0 10px; font-size: 12px;" @click="applyRightFilter">查询</el-button>
            <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 12px;" @click="resetRightFilter">重置</el-button>
            <span class="right-filter-hint">共 {{ scheduledList.length }} 行</span>
          </div>
          <el-table
            ref="rightTableRef"
            :data="pagedScheduledList"
            :row-key="rightRowKey"
            border
            :height="rightTableHeight"
            highlight-current-row
            :row-class-name="rightRowClassName"
            v-loading="rightLoading"
            @selection-change="onRightSelectionChange"
            @current-change="onRightCurrentChange"
            @sort-change="onRightSortChange"
            @row-contextmenu="onRowContextMenu"
            @header-dragend="rightHdr.onResize"
          >
            <!-- reserve-selection + 稳定 row-key：翻页后勾选不丢（撤销/高亮基于全量行对象） -->
            <el-table-column type="selection" width="46" align="center" reserve-selection />
            <!-- 2026-12-01 数据驱动列：与物料请购追踪同款表头（拖拽/排序/过滤/冻结/显隐/列宽 + 本地记忆） -->
            <el-table-column
              v-for="col in rightHdr.visibleCols.value"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              :width="col.width"
              :align="col.align || ''"
              :fixed="col.fixed"
              :show-overflow-tooltip="col.showOverflow !== false"
            >
              <template #header>
                <span class="hdr-inner" @contextmenu.prevent="rightHdr.openMenu">
                  <span class="hdr-label"><span class="hdr-label-text" :data-colkey="col.key">{{ col.label }}</span></span>
                  <!-- 2026-12-01 Excel 式：表头只显示一个三角箭头，点开后同时提供排序与值勾选筛选 -->
                  <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                    <template #reference>
                      <span class="hdr-auto" :class="{ 'is-active': rightHdr.hasFilterVal(rightHdr.filters[col.key]) || rightHdr.sortState.prop === col.key }" title="排序和筛选">▾</span>
                    </template>
                    <div class="hdr-auto-body">
                      <div class="hdr-auto-actions">
                        <el-button link size="small" @click="rightHdr.setSort(col.key, 'asc')">↑ 升序</el-button>
                        <el-button link size="small" @click="rightHdr.setSort(col.key, 'desc')">↓ 降序</el-button>
                        <el-button link size="small" @click="rightHdr.setSort(col.key, '')">取消排序</el-button>
                      </div>
                      <div class="hdr-auto-sep"></div>
                      <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                      <!-- 搜索值同时作为文本筛选直接作用于表格（包含匹配），不再只是缩小候选值列表 -->
                      <el-input :model-value="hdrValueSearch[col.key]" size="small" clearable placeholder="搜索值"
                        @input="v => { hdrValueSearch[col.key] = v; rightHdr.setSearchFilter(col.key, v) }" />
                      <div class="hdr-auto-checks">
                        <el-checkbox
                          :model-value="(rightHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).length > 0) && rightHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || '')).every(v => (rightHdr.filters[col.key].vals || []).includes(v))"
                          @change="v => rightHdr.setAllValues(col.key, rightHdr.distinctValues(col.key).filter(x => x.includes(hdrValueSearch[col.key] || '')), v)"
                        >全选</el-checkbox>
                        <el-checkbox v-for="v in rightHdr.distinctValues(col.key).filter(v => v.includes(hdrValueSearch[col.key] || ''))" :key="v"
                          :model-value="(rightHdr.filters[col.key].vals || []).includes(v)"
                          @change="c => rightHdr.toggleValue(col.key, v, c)">{{ v }}</el-checkbox>
                      </div>
                      <div class="hdr-auto-foot"><el-button size="small" @click="rightHdr.clearFilter(col.key); hdrValueSearch[col.key] = ''">清除筛选</el-button></div>
                    </div>
                  </el-popover>
                </span>
              </template>
              <template #default="{ row }">
                <el-input v-if="col.key === 'sfahuc001' && row._woLocked" v-model="row.sfahuc001" size="small" disabled placeholder="关联带回" style="width: 100%" />
                <el-select v-else-if="col.key === 'sfahuc001'" v-model="row.sfahuc001" size="small" filterable clearable placeholder="请选择" :loading="row._woLoading" popper-class="wo-popper" style="width: 100%" @visible-change="(v) => v && ensureWorkOrderOptions(row)" @change="onWorkOrderChange(row)">
                  <el-option v-for="opt in (row._woOptions || [])" :key="opt.sfaadocno" :label="opt.sfaadocno" :value="opt.sfaadocno">
                    <span class="wo-opt-docno">{{ opt.sfaadocno }}</span><span class="wo-opt-qty">可排 {{ opt.kpsl ?? opt.sfaa012 }}</span>
                    <span class="wo-opt-start">开工 {{ opt.sfaa019 }}</span><span class="wo-opt-end">完工 {{ opt.sfaa020 }}</span>
                    <span class="wo-opt-srcno">来源单号 {{ opt.sfaa022 }}</span><span class="wo-opt-srcseq">来源序号 {{ opt.sfaa023 }}</span>
                    <span class="wo-opt-orderqty">订单数量 {{ opt.xmdd005 }}</span>
                    <span class="wo-opt-flag" :class="{ 'is-default': opt.row_flag === 'Y' || opt.row_flag === '1' }">默认 {{ opt.row_flag }}</span>
                    <span class="wo-opt-status">{{ formatStatus(null, null, opt.sfaastus) }}</span>
                  </el-option>
                </el-select>
                <el-input-number v-else-if="col.key === 'sfahuc016'" :ref="(el) => setQtyInputRef(el, row)" v-model="row.sfahuc016" @change="clearRowError(row)" :controls="false" :min="0" size="small" style="width: 100%" />
                <el-date-picker v-else-if="col.key === 'sfahuc006' || col.key === 'sfahuc007'" v-model="row[col.key]" type="date" placeholder="选择日期" value-format="YYYY-MM-DD" size="small" style="width: 100%" />
                <span v-else-if="col.key === 'orderSchedulableQty'">{{ fmtNum(row.orderSchedulableQty) }}</span>
                <span v-else>{{ row[col.key] ?? '' }}</span>
              </template>
            </el-table-column>
          </el-table>
          <!-- 右表分页：默认每页 50 行；保存/自动匹配/去重都基于全量 scheduledList，翻页不丢勾选 -->
          <div class="right-pagination">
            <el-pagination
              v-model:current-page="rightPage"
              :page-size="rightPageSize"
              :total="rightDisplayList.length"
              layout="total, prev, pager, next"
              :pager-count="5"
              background
              @current-change="onRightPageChange"
            />
          </div>
        </div>
        <!-- 折叠态：右侧窄条，点击展开 -->
        <div v-if="rightCollapsed" class="collapsed-strip right" @click="toggleRight" title="展开排程明细">
          <el-icon><ArrowLeft /></el-icon>
          <span class="strip-text">排程明细</span>
        </div>
      </div>
    </el-card>

    <!-- 批量展开处理：实时进度 -->
    <el-dialog
      v-model="batchProgress.visible"
      :title="batchProgress.title || '批量展开处理'"
      width="460px"
      :show-close="false"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
    >
      <div style="padding: 6px 0 2px; font-size: 13px; color: #606266;">{{ batchProgress.text }}</div>
      <el-progress :percentage="batchProgress.percent" :status="batchProgress.percent >= 100 ? 'success' : undefined" />
    </el-dialog>

    <!-- 2026-12-02 主计划排程批处理进度：后端异步任务，关闭本窗口不影响执行；重新打开页面可恢复 -->
    <el-dialog
      v-model="batchTaskDialog.visible"
      title="主计划排程批处理进度"
      width="560px"
      :close-on-click-modal="false"
    >
      <div style="font-size: 12px; color: #909399; margin-bottom: 4px;">
        任务号 {{ batchTaskDialog.taskId || '-' }}（进度在服务端内存，关页面后重新打开仍可查看；logkuc_t 同步记录提交人/时间/完成时间/耗时/展开条数/进度/姓名）
      </div>
      <!-- 2026-12-07：进度条粗细对齐销售预测后台进度弹窗（stroke-width=16），轮询数据同源 -->
      <el-progress
        :percentage="batchTaskDialog.percent"
        :status="batchTaskDialog.progressStatus"
        :stroke-width="16"
        :format="(p) => batchTaskDialog.status === 'cancelled' ? '已终止' : batchTaskDialog.status === 'failed' ? '失败' : p + '%'"
      />
      <div style="padding: 8px 0 2px; font-size: 13px; color: #606266;">当前阶段：{{ batchTaskDialog.stage || '-' }}</div>
      <div style="font-size: 12px; color: #909399;">已用时：{{ formatBatchElapsed(batchTaskDialog.elapsedMs) }}</div>
      <div v-if="batchTaskDialog.result" style="margin-top: 8px; padding: 8px; background: #f5f7fa; font-size: 12px; line-height: 1.6; white-space: pre-wrap;">{{ batchTaskDialog.result }}</div>
      <template #footer>
        <el-button size="small" @click="batchTaskDialog.visible = false">关闭</el-button>
        <el-button
          v-if="batchTaskDialog.cancelable"
          size="small"
          type="danger"
          :loading="batchCancelling"
          @click="onCancelBatchProcess"
        >终止任务</el-button>
      </template>
    </el-dialog>

    <!-- 右键菜单 -->
    <div
      v-if="ctxMenu.visible"
      class="ctx-menu"
      :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
      @contextmenu.prevent
    >
      <div class="ctx-menu-item" @click="onCtxOrderDetail">显示订单展开详情</div>
      <div class="ctx-menu-item" @click="onCtxOrderSchedule">显示订单排程</div>
      <div class="ctx-menu-item" @click="onHideUnfinished">隐藏未出货订单</div>
      <div class="ctx-menu-item" @click="onShowUnfinished">显示未出货订单</div>
    </div>
    <!-- 2026-12-01 列头右键菜单：显示/隐藏 + 冻结左/右 + 恢复默认（与物料请购追踪一致，设置自动本地保存） -->
    <div v-if="planHdr.menu.show || rightHdr.menu.show" class="hdr-colmenu"
      :style="{ left: (planHdr.menu.show ? planHdr.menu : rightHdr.menu).x + 'px', top: (planHdr.menu.show ? planHdr.menu : rightHdr.menu).y + 'px' }">
      <div class="hdr-colmenu-head">
        <span>显示列（取消勾选即隐藏）</span>
        <span class="hdr-colmenu-ops">
          <el-button link size="small" type="primary" @click="(planHdr.menu.show ? planHdr : rightHdr).setAllVisible(true)">全选</el-button>
          <el-button link size="small" type="primary" @click="(planHdr.menu.show ? planHdr : rightHdr).setAllVisible(false)">全不选</el-button>
        </span>
      </div>
      <div class="hdr-colmenu-body">
        <div v-for="c in (planHdr.menu.show ? planHdr : rightHdr).cols.value" :key="c.key" class="hdr-colmenu-item">
          <el-checkbox :model-value="c.visible !== false" @change="(v) => (planHdr.menu.show ? planHdr : rightHdr).applyVisible(c.key, v)">{{ c.label }}</el-checkbox>
          <span class="hdr-colmenu-fixed">
            <el-checkbox :model-value="!!c.fixed" title="冻结该列（默认左侧，可切换左/右）" @change="(v) => (planHdr.menu.show ? planHdr : rightHdr).setFixed(c.key, v ? 'left' : '')">冻结</el-checkbox>
            <el-radio-group v-if="c.fixed" :model-value="c.fixed" size="small" @change="(v) => (planHdr.menu.show ? planHdr : rightHdr).setFixed(c.key, v)">
              <el-radio-button label="left">左</el-radio-button><el-radio-button label="right">右</el-radio-button>
            </el-radio-group>
          </span>
        </div>
      </div>
      <div class="hdr-colmenu-foot">
        <el-button size="small" @click="(planHdr.menu.show ? planHdr : rightHdr).resetToDefault()">恢复默认</el-button>
        <el-button size="small" type="primary" @click="planHdr.menu.show ? planHdr.menu.show = false : rightHdr.menu.show = false">关闭</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProgressButton from './ProgressButton.vue' // 2026-12-07 后台进度按钮统一带实时进度条
import { Expand, Fold, ArrowLeft, ArrowRight, List, Share } from '@element-plus/icons-vue'
import { fetchBomTree, fetchBatchBomTree, batchQuerySfahuc, batchDeleteSfahuc, queryItemBasicInfoBatch, queryUnfinishedOrders, queryBackupOrders, queryOpeningData, importOpeningData, querySfahucSchedule, saveSfahucSchedule, deleteSfahucSchedule, querySfagucMain, saveSfagucMain, deleteSfagucMain, linkWorkOrdersForPlan, matchWorkOrdersForPlanImport, fetchSchedulableWorkOrders, queryWorkOrderBySource, queryOrderScheduledQty, batchQueryOrderScheduledQty, searchItemDesc, batchSearchItemDesc, queryItemBasicInfo, batchQueryItemInfo, queryLinesByCostCenter, queryPlanDeptOptions, WORK_ORDER_STATUS_MAP, TOKEN, batchQueryWorkOrderBySource, batchQuerySchedulableWorkOrders, submitMainPlanBatch, queryMainPlanBatchProgress, queryLatestMainPlanBatch, cancelMainPlanBatch, queryAutoScheduleRows, queryAvailableStockByItems } from '../api/pendingOrders.js'
import { queryOoemuc } from '../api/ooemuc.js'
import { queryDept } from '../api/budget.js'
import { queryOolfuc } from '../api/plannerCostCenter.js'   // 2026-11-28 主计划「生产部门」下拉按计划员成本中心维护配置限定
import { useTableHeaderPrefs } from '../composables/useTableHeaderPrefs.js' // 2026-12-01 主计划/右表表头风格（拖拽/排序/过滤/冻结/显隐/列宽+本地记忆）
import { canFunc, hasAllDeptPermission, MODULE, FUNC } from '../permission.js'

const form = reactive({
  orderNo: '',
  costCenter: '',
  customerOrderNo: '',
  orderSeq: '',
  estimatedDate: '',
  site: 'NBYL',
  enterpriseCode: '60',
  itemNo: '',
  // 未出货订单明细查询条件（单头没有的，补充到单头，空值不传后端）
  deliveryDateStart: '',   // 交货日期下限 xmdd011_start
  deliveryDateEnd: '',     // 交货日期上限 xmdd011_end
  orderDateStart: '',      // 订单日期下限 xmdadocdt_start
  orderDateEnd: '',        // 订单日期上限 xmdadocdt_end
  productName: '',         // 品名 pmaal004
  salesman: '',            // 业务员 ooag011
  replenishStrategy: ['2'], // 补货策略 imaf013（1采购件/2自制件/3委外件，多选 → 以逗号拼接，如 '1,2,3'；默认选自制件）
  prodDept: '',             // 生产部门代码（imae035/ooefl001）；2026-11-28 UI 从单头移到左表（订单表）表头，字段与过滤口径不变
  hidePhantom: true         // 不展示虚拟件（true → x_flag='N'，虚拟件的下阶上移到父级）
})
// 生产部门默认带当前账号所在部门：登录时 /auth 返回的 deptInfo.deptNo（来源 ooag_t.ooag003）
// 2026-12-09 权限部门 all：不限部门/业务员，左表订单查询默认不带部门条件
try {
  form.prodDept = hasAllDeptPermission(MODULE.MAIN_SCHEDULE) ? '' : (JSON.parse(localStorage.getItem('deptInfo') || '{}')?.deptNo || '')
} catch (e) {
  form.prodDept = ''
}

/** BOM 结构树数据 */
const bomTree = ref([])
const treeLoading = ref(false)
const expandAll = ref(true)
const treeMode = ref(true)        // true=树形目录，false=平铺
const tableRef = ref(null)
const tableHeight = ref(300)
let treeSeq = 0   // 全局递增，不随加载复位：保证 row-key 跨刷新唯一，避免 el-table 复用旧 <tr> 导致 hover-row 灰底残留

/** 主计划排程档（sfaguc_t）：位于未交订单与 BOM 展开表之间，全字段增删改查。
 *  2026-11-25 用户口径：主键=账套+据点+订单号+序号+品号；已保存行主键只读，新增行主键可编辑。 */
const planList = ref([])
const planLoading = ref(false)
const planTableRef = ref(null)
const planTableHeight = ref(300)
// 2026-12-01 主计划表列定义（列顺序/显示/冻结/宽度/筛选/排序由 useTableHeaderPrefs 按用户持久化到本地）
const DEFAULT_PLAN_COLS = [
  { key: 'sfagucseq', label: '序号', width: 60, align: 'center', numeric: true },
  { key: 'sfaguc016', label: '成本中心编号', width: 90 },
  { key: 'sfaguc015', label: '线体', width: 110, required: true },
  { key: 'sfaguc017', label: '人数配置', width: 75, align: 'right', numeric: true, required: true },
  { key: 'sfaguc002', label: '订单号', width: 115 },
  { key: 'sfaguc005', label: '序号', width: 48, align: 'center', numeric: true },
  { key: 'ooag011', label: '业务员', width: 80 },
  { key: 'customerName', label: '客户', width: 100 },
  { key: 'sfaguc006', label: '品号', width: 100 },
  { key: 'itemName', label: '品名', width: 110 },
  { key: 'itemSpec', label: '规格', width: 100 },
  { key: 'sfaguc003', label: '需求总数', width: 85, align: 'right', numeric: true },
  { key: 'sfaguc004', label: '供给总数', width: 85, align: 'right', numeric: true },
  { key: 'sfaguc007', label: 'UPPH值', width: 75, align: 'right', numeric: true },
  { key: 'sfaguc008', label: '工单号', width: 115 },
  { key: 'sfaguc009', label: '开工日期', width: 105, date: true },
  { key: 'sfaguc010', label: '完工日期', width: 105, date: true },
  { key: 'sfaguc011', label: '订单交期', width: 105, date: true },
  { key: 'sfaguc012', label: '计划员', width: 85 },
  { key: 'planUserName', label: '姓名', width: 70 },
  { key: 'sfaguc013', label: '计划日期', width: 105, date: true },
  { key: 'sfaguc014', label: '阶数', width: 60, align: 'center', numeric: true }
]
const planHdr = useTableHeaderPrefs({
  prefix: 'ms_plan_hdr', defaults: DEFAULT_PLAN_COLS, tableRef: planTableRef,
  numericKeys: ['sfagucseq', 'sfaguc017', 'sfaguc005', 'sfaguc003', 'sfaguc004', 'sfaguc007', 'sfaguc014'],
  dateKeys: ['sfaguc009', 'sfaguc010', 'sfaguc011', 'sfaguc013']
})
/** 2026-11-28 主计划档已排订单集合：订单号||订单序号（同订单号+同序号即视为已排，不比品号）。
 *  左表未出货订单与新增行「订单号」下拉共用此口径过滤，避免重复排产；含尚未保存的新增行。 */
const plannedOrderPairSet = () => {
  const set = new Set()
  for (const p of planList.value) {
    const no = String(p?.sfaguc002 ?? '').trim()
    const seq = String(p?.sfaguc005 ?? '').trim()
    if (no && seq) set.add(`${no}||${seq}`)
  }
  return set
}

const planSelectedRows = ref([])
const planPage = ref(1)
const planPageSize = 50
// 2026-11-25：整表编辑模式开关。false=只读，禁止对主计划表任何写操作（含新增/删除/保存/从订单获取/改字段/勾选）；
// 点「编辑」才开放，保存成功或重新查询后自动回到只读。
const planEditable = ref(false)
// 2026-11-26：主计划 Excel 导入导出。列定义同时驱动导出模板表头与导入字段映射，避免两处口径不一致。
const PLAN_EXCEL_COLUMNS = [
  // 2026-11-27 新增序号列（DB sfamucseq），与表格首列一致；Excel 表头用「行序号」避免与订单序号混淆
  { label: '行序号', field: 'sfagucseq', required: false, note: '主计划首列序号(sfamucseq)，数字；与下方订单序号不同' },
  // 2026-11-26 新增字段，与表格列顺序一致放最前面；导入按中文表头匹配，不影响旧模板列顺序
  { label: '成本中心编号', field: 'sfaguc016', required: false, note: '默认取工单成本中心 sfaa068，可手工改；线体下拉按此联动' },
  { label: '线体', field: 'sfaguc015', required: false, note: '产线名称，按成本中心编号联动；可从下拉选或手工填' },
  { label: '人数配置', field: 'sfaguc017', required: false, note: '产线按排人数，数字' },
  { label: '订单号', field: 'sfaguc002', required: true, note: '主键之一，必填' },
  // 2026-12-03：工单号+序号都留空时，按 订单号+品号 从 sfaa_t 自动带出 sfaa023/sfaadocno 并拆行
  { label: '序号', field: 'sfaguc005', required: true, note: '主键之一，整数；与工单号同时留空时按订单号+品号自动带出' },
  { label: '品号', field: 'sfaguc006', required: true, note: '主键之一，必填；自动带出工单时匹配 sfaa010' },
  { label: '需求总数', field: 'sfaguc003', required: false, note: '数值；自动匹配行取工单生产数量 sfaa012' },
  { label: '供给总数', field: 'sfaguc004', required: false, note: '数值；自动匹配行取工单生产数量 sfaa012' },
  { label: 'PPH', field: 'sfaguc007', required: false, note: '数值' },
  { label: '工单号', field: 'sfaguc008', required: false, note: '多张工单用空格分隔；与序号同时留空时按订单号+品号自动匹配并拆行' },
  { label: '开工日期', field: 'sfaguc009', required: false, note: 'YYYY-MM-DD；保存时若变更会同步 sfaa_t.sfaa019' },
  { label: '完工日期', field: 'sfaguc010', required: false, note: 'YYYY-MM-DD；保存时若变更会同步 sfaa_t.sfaa020' },
  { label: '订单交期', field: 'sfaguc011', required: false, note: 'YYYY-MM-DD' },
  { label: '计划员', field: 'sfaguc012', required: false, note: '工号/账号' },
  { label: '计划日期', field: 'sfaguc013', required: false, note: 'YYYY-MM-DD' }
]
const planExcelFileRef = ref(null)
const importingPlanExcel = ref(false)
// 2026-11-26：Excel 日期写法不统一（2026/12/3、2026-12-03、带时分秒等），
// el-date-picker 只认 YYYY-MM-DD；导入时统一规范化，否则「有值但显示空白」。
const PLAN_DATE_FIELDS = ['sfaguc009', 'sfaguc010', 'sfaguc011', 'sfaguc013']
const normalizePlanDate = (v) => {
  if (v === undefined || v === null) return ''
  const s = String(v).trim()
  if (!s) return ''
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s
  const m = s.match(/^(\d{4})[\/\-\.](\d{1,2})[\/\-\.](\d{1,2})/)
  if (m) return `${m[1]}-${m[2].padStart(2, '0')}-${m[3].padStart(2, '0')}`
  return s // 无法识别的保持原值，交给用户核对
}
// 2026-11-27 主计划查询默认排程日期：今天 ~ 今天+7 天（本地日期，避免 UTC 差一天）
const localYMD = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
const defaultPlanDateRange = () => {
  const today = new Date()
  const end = new Date(today.getTime() + 7 * 86400000)
  return [localYMD(today), localYMD(end)]
}
// 主计划表上方查询条件：订单号/品号 + 2026-11-27 排程日期区间/成本中心/生产部门
const planQuery = reactive({
  docNo: '', itemNo: '',
  planDateRange: defaultPlanDateRange(),
  costCenter: '',
  // 2026-11-28 生产部门默认带当前登录账号所在部门（deptInfo.deptNo，来源 ooag_t.ooag003），可手工改
  // 2026-12-09 权限部门 all：默认不限生产部门，可查看全部业务员的主计划
  prodDept: (() => {
    if (hasAllDeptPermission(MODULE.MAIN_SCHEDULE)) return ''
    try { return JSON.parse(localStorage.getItem('deptInfo') || '{}')?.deptNo || '' } catch (e) { return '' }
  })()
})
// 成本中心/生产部门下拉数据源（同一张 ooeg_t，成本中心 ooeg003='3'，生产部门全部）
const planCostCenterOptions = ref([])
const planProdDeptOptions = ref([])
/** 2026-11-28 主计划「订单号」下拉：选项来源与左表订单查询同一后端 /queryUnfinishedOrders。
 *  一次性取回未出货订单的 订单号+品号 明细，前端按品号过滤，供两处使用：
 *  1) 查询条「订单号」下拉：按查询条品号(planQuery.itemNo)过滤；
 *  2) 表格新增行「订单号」单元格下拉：按该行品号(sfaguc006)过滤——先录品号，下拉只列该品号对应的订单。
 *  品号为空时不限订单（全部可选）。品号→订单号 预建索引，避免每行渲染时全量扫描。 */
const planOrderUniqueNos = ref([])          // 全部订单号（去重，品号为空时全可选）
const planOrderItemMap = ref(new Map())    // 品号 -> [订单号...]
const planOrderRawRows = ref([])           // 原始订单行（含 品名/未交量/交期/客户/业务员/成本中心，行下拉展示与回填用）
const planOrderOptionsLoading = ref(false)
const loadPlanOrderOptions = async () => {
  planOrderOptionsLoading.value = true
  try {
    const body = {
      token: TOKEN,
      xmddent: form.enterpriseCode || '60',
      xmddsite: form.site || 'NBYL'
    }
    const res = await queryUnfinishedOrders(body)
    const list = res.data?.list ?? res.data?.data?.list ?? []
    planOrderRawRows.value = Array.isArray(list) ? list : [] // 后端硬上限 300 条，与左表同源
    const seenNos = new Set()
    const nos = []
    const itemMap = new Map()
    for (const r of list) {
      const no = String(r.xmdddocno ?? '').trim()
      if (!no) continue
      if (!seenNos.has(no)) { seenNos.add(no); nos.push(no) }
      const item = String(r.xmdd001 ?? '').trim()
      if (item) {
        if (!itemMap.has(item)) itemMap.set(item, [])
        if (!itemMap.get(item).includes(no)) itemMap.get(item).push(no)
      }
    }
    planOrderUniqueNos.value = nos
    planOrderItemMap.value = itemMap
  } catch (e) {
    // 下拉加载失败不阻断查询：两处下拉都保留 allow-create 手工输入能力
    planOrderUniqueNos.value = []
    planOrderItemMap.value = new Map()
    planOrderRawRows.value = []
  } finally {
    planOrderOptionsLoading.value = false
  }
}
/** 按品号生成订单号下拉选项：品号有值→只列该品号对应的订单（精确匹配）；品号为空→全部订单 */
const buildPlanOrderOptions = (itemNo) => {
  const it = String(itemNo ?? '').trim()
  const nos = it ? (planOrderItemMap.value.get(it) || []) : planOrderUniqueNos.value
  return nos.map(no => ({ value: no, label: no }))
}
// 查询条「订单号」下拉选项：随查询条品号联动（computed 自动跟随，无需防抖请求）
const planOrderOptions = computed(() => buildPlanOrderOptions(planQuery.itemNo))
/** 表格新增行「订单号」下拉选项：一行一个 订单号+序+品号 选项，展示左表同款信息；
 *  按该行品号(sfaguc006)过滤——先录品号，下拉只列该品号对应的订单（模板内调用，随行品号变化自动更新）。
 *  2026-11-28 去重口径：主计划档(planList，含尚未保存的新行)已有相同「订单号+订单序号」的订单行不再显示，
 *  避免重复新增；同订单号不同序号仍可分别选。查询条下拉不受此限（它用于查询已有主计划档）。 */
const planRowOrderPickOptions = (row) => {
  const it = String(row?.sfaguc006 ?? '').trim()
  // 已在主计划档的 订单号||序号 集合（与左表过滤同口径，复用同一函数）
  const plannedPairs = plannedOrderPairSet()
  const seen = new Set()
  const opts = []
  for (const r of planOrderRawRows.value) {
    const no = String(r.xmdddocno ?? '').trim()
    if (!no) continue
    if (it && String(r.xmdd001 ?? '').trim() !== it) continue
    const seq = String(r.xmddseq ?? '').trim()
    const item = String(r.xmdd001 ?? '').trim()
    if (plannedPairs.has(`${no}||${seq}`)) continue // 已排过（主计划档有同订单号+序号）→ 不显示
    const key = `${no}||${seq}||${item}`
    if (seen.has(key)) continue
    seen.add(key)
    opts.push({
      value: key,
      label: `${no} ${seq} ${item}`,
      docNo: no, seq, itemNo: item,
      itemName: r.imaal003 ?? '',
      undqty: r.undqty ?? '',
      dueDate: r.xmdd011 ? String(r.xmdd011).slice(0, 10) : '',
      customer: r.customerName || r.pmaal004 || '',
      salesman: r.ooag011 ?? '',
      proddept: r.proddept ?? ''
    })
  }
  return opts
}
/** 下拉选中订单/品号 → 整行回填主计划，口径与「从订单获取」完全一致：
 *  002=订单号 / 005=序号 / 006=品号 / 011=交期(截10位)，003=未交量(undqty，缺失=订单量-已出货量)，
 *  008/009/010(工单号/开工/完工)、004 供给数量、007 UPPH(ecba_t 标准工时算) 由关联工单接口回填；
 *  品名/业务员/客户 随行带出（只显示不落库）。 */
const fillPlanRowFromOrder = async (row, docNo, seq, item) => {
  row.sfaguc002 = docNo
  row.sfaguc005 = seq
  row.sfaguc006 = item
  const src = planOrderRawRows.value.find(r =>
    String(r.xmdddocno ?? '').trim() === docNo
    && String(r.xmddseq ?? '').trim() === seq
    && String(r.xmdd001 ?? '').trim() === item)
  row.sfaguc003 = (src && String(src.undqty ?? '').trim() !== '')
    ? src.undqty
    : (src ? String(Number(src.xmdd006 ?? 0) - Number(src.xmdd014 ?? 0)) : '')
  row.sfaguc007 = ''
  row.sfaguc011 = src?.xmdd011 ? String(src.xmdd011).slice(0, 10) : ''
  row.itemName = src?.imaal003 || ''
  row.ooag011 = src?.ooag011 || ''
  row.customerName = src?.customerName || src?.pmaal004 || ''
  // 关联工单回填：同「从订单获取」的单行版（008=多工单号空格拼接 / 009=最早开工 / 010=最晚完工）
  try {
    const res = await linkWorkOrdersForPlan(
      [{ docNo, docSeq: seq, itemNo: item }],
      form.enterpriseCode || '60', form.site || 'NBYL'
    )
    const l = (res.data?.list ?? res.data?.data?.list ?? [])[0]
    if (l) {
      row.sfaguc008 = l.workOrders || ''
      row.sfaguc009 = l.startDate || ''
      row.sfaguc010 = l.endDate || ''
      row.sfaguc004 = l.supplyQty ?? '0' // 供给数量 = SUM(sfaa012)，与「从订单获取」同口径
      // 2026-11-30 UPPH：pph 由后端按品号查 ecba_t.ecbaua050(ecba001=品号, ecba002='01') 算
      // ROUND(3600/标准工时) 并保留 2 位，与工单是否关联无关；「从订单获取」也是取这个字段
      if (l.pph) row.sfaguc007 = l.pph
      if (!row.sfaguc016 && l.costCenter) row.sfaguc016 = l.costCenter // 成本中心编号默认取工单成本中心 sfaa068
      if (!row.sfaguc011 && l.deliveryDate) row.sfaguc011 = String(l.deliveryDate).slice(0, 10)
    }
  } catch (e) {
    // 关联工单失败不阻断：字段留空，保存后重查会再带
    console.warn('[主计划] 下拉选中后关联工单失败', e?.message || e)
  }
  // 选中后立即重过滤左表：该订单（订单号+序号）不再显示，避免重复排产
  setUnfinishedList(unfinishedRawList.value)
}
/** 2026-11-28 订单号下拉选中：组合值「订单号||序||品号」→ 整行回填；手工输入时只填订单号 */
const onPlanRowOrderPick = async (row, pickVal) => {
  const val = String(pickVal ?? '').trim()
  if (!val) return
  if (!val.includes('||')) { row.sfaguc002 = val; return }
  const [docNo, seq, item] = val.split('||').map(s => String(s ?? '').trim())
  await fillPlanRowFromOrder(row, docNo, seq, item)
}
/** 2026-12-01 品号下拉选项：与订单号下拉同源（左表未出货订单），以「品号」为维度去重（一个品号一条）。
 *  若该行已选订单号/序号，只列该订单下的品号；主计划档已排的 订单号+序号 仍排除；
 *  展示内容与订单号下拉完全一致（订单号/序/品号/品名/未交量/交期/客户/业务员/成本中心）。 */
const planRowItemPickOptions = (row) => {
  const docNo = String(row?.sfaguc002 ?? '').trim()
  const seq = String(row?.sfaguc005 ?? '').trim()
  const planned = plannedOrderPairSet()
  const map = new Map()
  for (const r of planOrderRawRows.value) {
    const no = String(r.xmdddocno ?? '').trim()
    const rSeq = String(r.xmddseq ?? '').trim()
    const item = String(r.xmdd001 ?? '').trim()
    if (!no || !item) continue
    if (docNo && no !== docNo) continue
    if (seq && rSeq !== seq) continue
    if (planned.has(`${no}||${rSeq}`)) continue
    if (!map.has(item)) map.set(item, r) // 同品号多张订单时以第一条为代表展示
  }
  return [...map.entries()].map(([item, r]) => ({
    value: item,
    label: item,
    docNo: String(r.xmdddocno ?? '').trim(),
    seq: String(r.xmddseq ?? '').trim(),
    itemNo: item,
    itemName: r.imaal003 ?? '',
    undqty: r.undqty ?? '',
    dueDate: r.xmdd011 ? String(r.xmdd011).slice(0, 10) : '',
    customer: r.customerName || r.pmaal004 || '',
    salesman: r.ooag011 ?? '',
    proddept: r.proddept ?? ''
  }))
}
/** 2026-12-01 品号下拉选中：若该行已选订单号/序号，只在该订单下匹配该品号；
 *  否则从所有未排订单里取该品号的第一条订单行，整行回填（订单号/序号一并带出）。
 *  手工输入时只填品号。 */
const onPlanRowItemPick = async (row, pickVal) => {
  const item = String(pickVal ?? '').trim()
  if (!item) return
  const docNo = String(row?.sfaguc002 ?? '').trim()
  const seq = String(row?.sfaguc005 ?? '').trim()
  const planned = plannedOrderPairSet()
  const src = planOrderRawRows.value.find(r =>
    String(r.xmdd001 ?? '').trim() === item
    && (!docNo || String(r.xmdddocno ?? '').trim() === docNo)
    && (!seq || String(r.xmddseq ?? '').trim() === seq)
    && !planned.has(`${String(r.xmdddocno ?? '').trim()}||${String(r.xmddseq ?? '').trim()}`))
  if (!src) { row.sfaguc006 = item; return }
  await fillPlanRowFromOrder(row, String(src.xmdddocno ?? '').trim(), String(src.xmddseq ?? '').trim(), item)
}
/** 主计划新增行默认值（2026-11-25）：计划员=当前登录账号，计划日期=今天（本地日期，避免 UTC 差一天）；
 *  姓名 planUserName 由后端查询时从 ooag_t.ooag011 带出，只显示不落库。 */
const planDefaults = () => {
  const d = new Date()
  const today = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return { sfaguc012: localStorage.getItem('userAccount') || '', sfaguc013: today, planUserName: '' }
}

/** 2026-11-27 主计划行级权限：计划员(sfaguc012) ≠ 当前登录账号时，该行只读，不能改也不能删；
 *  tiptop 超级账号例外，可编辑全部行。计划员为空的行按可编辑处理（新增/导入未填时默认当前账号）。 */
const planCurrentUserAccount = () => {
  const fallback = () => { try { return JSON.parse(localStorage.getItem('deptInfo') || '{}')?.username || '' } catch { return '' } }
  return String(localStorage.getItem('userAccount') || fallback()).trim().toLowerCase()
}
const isPlanRowEditable = (row) => {
  const user = planCurrentUserAccount()
  if (user === 'tiptop') return true
  // 2026-12-09 权限部门 all：不限计划员，全部业务员的主计划行都可编辑/删除/保存
  if (hasAllDeptPermission(MODULE.MAIN_SCHEDULE)) return true
  const owner = String(row?.sfaguc012 ?? '').trim().toLowerCase()
  return !owner || owner === user
}
const canEditPlanRow = (row) => planEditable.value && isPlanRowEditable(row)

/** 2026-11-27 主计划序号(sfamucseq / 前端 sfagucseq)默认值：当前列表最大序号+1；
 *  首列仍可手工改；导入 Excel 未填时也用此规则补齐，避免落库全是 0。 */
const nextPlanSeq = () => {
  let max = 0
  for (const r of planList.value || []) {
    const n = parseInt(String(r?.sfagucseq ?? '').trim(), 10)
    if (!Number.isNaN(n) && n > max) max = n
  }
  return String(max + 1)
}

/** 2026-11-26 线体下拉：按行上的成本中心编号(sfaguc016)联动加载 ooeluc_t.ooeluc003，
 *  懒加载（下拉展开才查），结果缓存到行上避免重复请求。成本中心为空时线体选项清空。 */
const loadPlanLineOptions = async (row) => {
  if (!row) return
  const cc = String(row.sfaguc016 ?? '').trim()
  if (!cc) { row._lineOptions = []; return }
  if (row._lineOptionsKey === cc && row._lineOptions) return
  row._lineLoading = true
  try {
    const res = await queryLinesByCostCenter({ ent: form.enterpriseCode || '60', site: form.site || 'NBYL', costCenter: cc })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    row._lineOptions = (Array.isArray(list) ? list : []).map(o => ({ value: o.lineName ?? '', label: o.lineName ?? '' })).filter(o => o.value)
    row._lineOptionsKey = cc
  } catch (e) {
    row._lineOptions = []
    ElMessage.warning('加载线体下拉失败: ' + (e.response?.data?.message || e.message))
  } finally {
    row._lineLoading = false
  }
}
/** 成本中心编号改动：清掉线体缓存与旧值，避免选到别的成本中心的线体；下次展开下拉时重新加载 */
const onPlanCostCenterChange = (row) => {
  if (!row) return
  row._lineOptions = null
  row._lineOptionsKey = ''
  row.sfaguc015 = ''
}
let planRowSeq = 0
const planRowKey = (row) => {
  if (!row?._rid) row._rid = ++planRowSeq
  return row._rid
}
// 2026-12-01 表头筛选/排序作用于全量主计划档，分页只切可见结果（与物料请购追踪同口径）
const planDisplayList = computed(() => planHdr.applyTo(planList.value))
const pagedPlanList = computed(() => {
  const start = (planPage.value - 1) * planPageSize
  return planDisplayList.value.slice(start, start + planPageSize)
})
// 2026-12-01 修复「过滤值列表里有数据但表格空白」：表头筛选/排序后行数变少，页码必须回到第 1 页；
// 源数据变少也要把越界页码钳回最后一页，否则 slice 越界显示空表。
watch(() => [planHdr.filterCount.value, planHdr.sortState.prop, planHdr.sortState.order], () => { planPage.value = 1 })
watch(planDisplayList, (list) => {
  const pages = Math.max(1, Math.ceil(list.length / planPageSize))
  if (planPage.value > pages) planPage.value = pages
})
// 2026-11-25：只读模式禁止勾选主计划行。模板 :selectable 已挡一层，这里兜底：
// 若表格内部/程序触发让只读期仍产生选中，强制清空，避免删除或批量展开误用旧勾选。
// 2026-11-27 行级权限：只允许勾选「计划员=当前登录账号」或 tiptop 的行，防止误删他人计划
const isPlanSelectable = (row) => canEditPlanRow(row)
const onPlanSelectionChange = (rows) => {
  if (!planEditable.value) {
    planSelectedRows.value = []
    planTableRef.value?.clearSelection?.()
    return
  }
  // 兜底过滤：即使程序触发勾选，也只保留当前用户可编辑的行
  planSelectedRows.value = (rows || []).filter(isPlanRowEditable)
}

/** 2026-12-01 方向键导航状态：
 *  单击单元格/键盘移动焦点 → 方向键在单元格间跳转；
 *  鼠标双击进入文本编辑 → 方向键只在当前文本框内移动光标（与 Excel 一致）。 */
let planCellNavEnabled = true
const onPlanCellMouseDown = () => { planCellNavEnabled = true }
const onPlanCellDblClick = () => { planCellNavEnabled = false }
/** 2026-12-01 主计划表编辑态 Excel 式方向键导航：
 *  在单元格输入框内按 ↑/↓/←/→ 移动到上/下/左/右单元格的输入控件；跳过只读/纯文本格。
 *  只在 planEditable、非双击编辑态且没有下拉/日期面板展开时拦截。 */
const onPlanTableKeydown = async (e) => {
  if (!planEditable.value || !planCellNavEnabled) return
  if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(e.key)) return
  // 弹层展开时交给组件本身处理方向键
  const openPanel = Array.from(document.querySelectorAll('.el-select-dropdown, .el-picker__popper, .el-popover, .hdr-auto-pop'))
    .some(el => el && el.style.display !== 'none' && el.getBoundingClientRect().width > 0)
  if (openPanel) return
  const td = e.target?.closest?.('td')
  const tableEl = planTableRef.value?.$el
  if (!td || !tableEl?.contains(td)) return
  const tr = td.closest('tr')
  const rows = Array.from(tr?.parentElement?.querySelectorAll('tr.el-table__row') || [])
  const cells = Array.from(tr?.querySelectorAll('td') || [])
  const ri = rows.indexOf(tr)
  const ci = cells.indexOf(td) - 1 // 第 0 个是勾选列，之后按可见列顺序对应 planHdr.visibleCols
  if (ri < 0 || ci < 0) return
  const colCount = planHdr.visibleCols.value.length
  const findFocusable = (tdTarget) => {
    // el-select 的输入框本身带 readonly，也要能落焦（否则这些列会被跳过）
    return tdTarget?.querySelector('input:not([disabled]), textarea:not([disabled])') || null
  }
  let target = null
  if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
    const step = e.key === 'ArrowLeft' ? -1 : 1
    for (let c = ci + step; c >= 0 && c < colCount; c += step) {
      target = findFocusable(cells[c + 1])
      if (target) break
    }
  } else {
    const step = e.key === 'ArrowUp' ? -1 : 1
    for (let r = ri + step; r >= 0 && r < rows.length; r += step) {
      const rowCells = Array.from(rows[r].querySelectorAll('td'))
      target = findFocusable(rowCells[ci + 1])
      if (target) break
    }
    // 2026-12-01 用户要求：↓ 到底部时——先翻到下一页首行；已是最后一页/最后一行则新增一个空白行并把焦点落到同一列
    if (!target && e.key === 'ArrowDown') {
      e.preventDefault()
      const totalPages = Math.max(1, Math.ceil(planDisplayList.value.length / planPageSize))
      if (planPage.value < totalPages) {
        planPage.value++
      } else {
        onAddPlanRow()
      }
      await nextTick()
      const nextRows = Array.from(planTableRef.value?.$el?.querySelectorAll('.el-table__body-wrapper tbody tr.el-table__row') || [])
      const nextTr = planPage.value < totalPages ? nextRows[0] : nextRows[nextRows.length - 1]
      target = findFocusable(nextTr?.querySelectorAll('td')[ci + 1])
      if (target) {
        planCellNavEnabled = true // 程序移动焦点后保持单元格导航模式
        target.focus()
        if (typeof target.select === 'function') target.select()
      }
      return
    }
  }
  if (!target) return
  e.preventDefault()
  planCellNavEnabled = true
  target.focus()
  if (typeof target.select === 'function') target.select()
}

/** 右侧已排程明细（/querySfahuc 返回） */
const scheduledList = ref([])
const rightLoading = ref(false)
const rightTableRef = ref(null)
const rightTableHeight = ref(300)
// 2026-12-01 右表列定义（与物料请购追踪同款表头交互，按用户持久化）
const DEFAULT_RIGHT_COLS = [
  { key: 'sfahucseq', label: '项次', width: 35, align: 'center', numeric: true },
  { key: 'sfahuc004', label: '订单号', width: 125 },
  { key: 'sfahuc005', label: '订单序号', width: 40, align: 'center', numeric: true },
  { key: 'sfahuc026', label: '层级', width: 45, align: 'center', numeric: true },
  { key: 'sfahuc002', label: '品号', width: 95 },
  { key: 'itemName', label: '品名', width: 160 },
  { key: 'sfahuc011', label: '订单需求量', width: 70, align: 'right', numeric: true },
  // 2026-12-04 新增：工单展开逐阶算出的需求数量，放在可排数量前面供核对
  { key: 'sfahuc028', label: '需求数量', width: 70, align: 'right', numeric: true },
  { key: 'orderSchedulableQty', label: '可排数量', width: 70, align: 'right', numeric: true },
  { key: 'costCenterName', label: '成本中心名称', width: 100 },
  { key: 'sfahuc001', label: '工单号', width: 165 },
  { key: 'sfahuc016', label: '排程数量', width: 80, align: 'right', numeric: true },
  { key: 'sfahuc006', label: '预计开工日期', width: 110, date: true },
  { key: 'sfahuc007', label: '预计完工日期', width: 110, date: true },
  { key: 'sfahuc022', label: '需求日期', width: 110, date: true },
  { key: 'sfahuc008', label: '成本中心', width: 40 },
  { key: 'sfahuc009', label: '工单数量', width: 50, align: 'right', numeric: true },
  { key: 'sfaa049', label: '已发料套数', width: 50, align: 'right', numeric: true },
  { key: 'sfaa050', label: '已入库数量', width: 50, align: 'right', numeric: true },
  // 2026-12-04 上级工单号可含多张工单（空格分隔），加宽列宽；已有本地表头配置以用户拖拽为准
  { key: 'sfahuc025', label: '上级工单号', width: 180 },
  { key: 'sfahuc029', label: '上阶品号', width: 100 }
]
const rightHdr = useTableHeaderPrefs({
  prefix: 'ms_right_hdr', defaults: DEFAULT_RIGHT_COLS, tableRef: rightTableRef,
  numericKeys: ['sfahucseq', 'sfahuc005', 'sfahuc026', 'sfahuc011', 'sfahuc028', 'orderSchedulableQty', 'sfahuc016', 'sfahuc009', 'sfaa049', 'sfaa050'],
  dateKeys: ['sfahuc006', 'sfahuc007', 'sfahuc022']
})
const hdrValueSearch = reactive({}) // 2026-12-01 Excel 式筛选面板内的值搜索框（按列独立）
/** 命中排程的 订单号||订单序号 集合，用于左侧高亮 */
const scheduledKeys = ref(new Set())

// 2026-11-27 右表 Excel 导入导出。导出当前排程明细；导入按 工单号+品号 匹配更新已有行，不新增行。
const RIGHT_EXCEL_COLUMNS = [
  { label: '项次', field: 'sfahucseq', importable: false, note: '系统项次，只读' },
  { label: '订单号', field: 'sfahuc004', importable: false, note: '只读' },
  { label: '订单序号', field: 'sfahuc005', importable: false, note: '只读' },
  { label: '层级', field: 'sfahuc026', importable: false, note: 'BOM 层级，只读' },
  { label: '品号', field: 'sfahuc002', required: true, importable: false, note: '匹配键之一，必填' },
  { label: '品名', field: 'itemName', importable: false, note: '系统带出只读列' },
  { label: '订单需求量', field: 'sfahuc011', importable: false, note: '系统带出只读列' },
  { label: '需求数量', field: 'sfahuc028', importable: false, note: '工单展开逐阶算出，只读' },
  { label: '可排数量', field: 'orderSchedulableQty', importable: false, note: '系统带出只读列' },
  { label: '成本中心名称', field: 'costCenterName', importable: false, note: '系统带出只读列' },
  { label: '工单号', field: 'sfahuc001', required: true, importable: false, note: '匹配键之一，必填' },
  { label: '排程数量', field: 'sfahuc016', importable: true, note: '数字' },
  { label: '预计开工日期', field: 'sfahuc006', importable: true, note: 'YYYY-MM-DD' },
  { label: '预计完工日期', field: 'sfahuc007', importable: true, note: 'YYYY-MM-DD' },
  { label: '需求日期', field: 'sfahuc022', importable: true, note: 'YYYY-MM-DD' },
  { label: '成本中心', field: 'sfahuc008', importable: true, note: '成本中心编号' },
  { label: '工单数量', field: 'sfahuc009', importable: false, note: '系统带出只读列' },
  { label: '已发料套数', field: 'sfaa049', importable: false, note: '系统带出只读列' },
  { label: '已入库数量', field: 'sfaa050', importable: false, note: '系统带出只读列' },
  { label: '上级工单号', field: 'sfahuc025', importable: false, note: '系统带出只读列' },
  { label: '上阶品号', field: 'sfahuc029', importable: false, note: '系统带出只读列' }
]
const RIGHT_DATE_FIELDS = ['sfahuc006', 'sfahuc007', 'sfahuc022']
const rightExcelFileRef = ref(null)
const importingRightExcel = ref(false)

// 右表前端分页（用户 2026-11-25 口径）：默认每页 50 行，表格只显示当前页切片；
// 保存、自动匹配、去重、撤销仍基于全量 scheduledList，翻页不影响这些逻辑。
// row-key 用全局递增的 _rid：配合 selection 列的 reserve-selection 让勾选跨页保留；
// 不能复用计数器（el-table 会按 row-key 复用旧 <tr>，重复 key 会导致行内容错位）。
const rightPage = ref(1)
const rightPageSize = 50
// 2026-11-26 右表查询：订单号/序号/品号/成本中心编号/成本中心名称，前端本地过滤（不改 scheduledList 本体，
// 保存/自动匹配/去重仍基于全量）。点「查询」把输入框值固化到 applied，避免输入过程中表格跳动。
const rightFilter = reactive({ docNo: '', docSeq: '', itemNo: '', costCenter: '', costCenterName: '' })
const rightAppliedFilter = reactive({ docNo: '', docSeq: '', itemNo: '', costCenter: '', costCenterName: '' })
/** 2026-11-26 右表查询：按 5 条件去后端 sfahuc_t 查库（不是本地过滤），结果加载到右表。
 *  loadScheduled 内部已做日期规范化 + 快照，这里传 extraCond 把新条件带给 /querySfahuc。 */
const applyRightFilter = async () => {
  Object.assign(rightAppliedFilter, rightFilter)
  const f = rightFilter
  const extraCond = {}
  if (String(f.itemNo ?? '').trim()) extraCond.sfahuc002 = String(f.itemNo).trim()
  if (String(f.costCenter ?? '').trim()) extraCond.sfahuc008 = String(f.costCenter).trim()
  if (String(f.costCenterName ?? '').trim()) extraCond.costCenterName = String(f.costCenterName).trim()
  // 2026-11-28 新口径（用户要求）：没有选择主计划任何行（双击行会回填 docNo/docSeq，故此处即两者皆空）
  // 且右表 5 个表头条件全空时，点「查询」的范围 = 主计划当前查询出的所有记录（跨页 planList），
  // 不再回退按单头条件查全库；只要有任一条件则仍走条件查询（条件在结果里生效）。
  const hasAnyCond = !!(String(f.docNo ?? '').trim() || String(f.docSeq ?? '').trim() ||
    String(f.itemNo ?? '').trim() || String(f.costCenter ?? '').trim() || String(f.costCenterName ?? '').trim())
  if (!hasAnyCond && !selectedOrderNo.value) {
    await loadAllPlanScopeScheduled()
    return
  }
  await loadScheduled(
    String(f.docNo ?? '').trim() || null,
    String(f.docSeq ?? '').trim() || null,
    { extraCond }
  )
  rightPage.value = 1
}
const resetRightFilter = async () => {
  Object.assign(rightFilter, { docNo: '', docSeq: '', itemNo: '', costCenter: '', costCenterName: '' })
  Object.assign(rightAppliedFilter, { docNo: '', docSeq: '', itemNo: '', costCenter: '', costCenterName: '' })
  // 2026-11-28 新口径：重置=清空条件后重查，与「查询」口径一致——
  // 未选左侧订单行时范围为「主计划已查出的所有记录」；仍选中某订单行时保持该行范围（点左表行路径不变）
  if (!selectedOrderNo.value) {
    await loadAllPlanScopeScheduled()
    return
  }
  await loadScheduled(null, null, { extraCond: {} })
  rightPage.value = 1
}
/**
 * 2026-11-28 新口径：右表查询范围 = 主计划当前查询出的所有记录（planList 全量，跨页，不受分页影响）。
 * 做法：收集主计划行的 订单号(sfaguc002)+订单序号(sfaguc005) 去重成 pairs，
 * 分批调 /batchQuerySfahuc（动态 SQL 按 pairs 拼 OR 条件，长度有限，单批 200 组，
 * 参考 /queryMaterialPlan leftkeys 300 组上限的同类约束），结果按主键去重合并后整体替换右表。
 */
const loadAllPlanScopeScheduled = async () => {
  const pairMap = new Map()
  for (const r of planList.value) {
    const no = String(r.sfaguc002 ?? '').trim()
    const seq = String(r.sfaguc005 ?? '').trim()
    if (no) pairMap.set(`${no}||${seq}`, { no, seq })
  }
  if (!pairMap.size) {
    // 主计划当前无数据：右表清空（无范围即无明细）
    scheduledList.value = []
    scheduledKeys.value = new Set()
    rightPage.value = 1
    return
  }
  const pairs = [...pairMap.values()]
  rightLoading.value = true
  try {
    const CHUNK = 200
    const rowKey = (r) => `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`
    const merged = new Map()
    for (let i = 0; i < pairs.length; i += CHUNK) {
      const res = await batchQuerySfahuc({ pairs: pairs.slice(i, i + CHUNK) })
      const master = res.data?.master ?? []
      for (const r of (Array.isArray(master) ? master : [])) merged.set(rowKey(r), r)
    }
    // 与 loadScheduled 相同的规范化：日期截断为 YYYY-MM-DD + 保存字段快照，否则保存会出错
    const loaded = [...merged.values()].map((r) => {
      const row = {
        ...r,
        sfahuc006: toDateStr(r.sfahuc006),
        sfahuc007: toDateStr(r.sfahuc007),
        sfahuc022: toDateStr(r.sfahuc022),
        _woOptions: null,
        _woLoading: false
      }
      row._origin = saveFieldsOf(row)
      return row
    })
    scheduledList.value = loaded
    // 与 loadScheduled 一致：全量按「品号」升序（替代 el-table default-sort 分页后只排当前页的问题）
    scheduledList.value.sort((a, b) => String(a?.sfahuc002 ?? '').localeCompare(String(b?.sfahuc002 ?? ''), 'zh-CN', { numeric: true }))
    rightPage.value = 1
    scheduledKeys.value = new Set(scheduledList.value.map(rowKey))
    // 补 可排数量/品名/成本中心名称（显式查询需等补齐后再解除 loading）
    await fillLoadedRowExtras()
    if (rightCollapsed.value) rightCollapsed.value = false
  } catch (err) {
    ElMessage.error('获取排程明细失败: ' + (err.response?.data?.message || err.message))
    scheduledList.value = []
    scheduledKeys.value = new Set()
    rightPage.value = 1
  } finally {
    rightLoading.value = false
  }
}
// 2026-11-26 改为查库后，右表数据本身就是查询结果，不再做本地二次过滤（保留 applied 仅供展示当前条件）
const filteredScheduledList = computed(() => scheduledList.value)
/** 2026-11-26 点主计划行：右表自动带出该行对应订单+序号的展开明细。
 *  复用右表查询过滤（同步输入框与固化条件），不清空也不改动 scheduledList 本体。 */
const onPlanRowClick = async (row) => {
  if (!row) return
  const docNo = String(row.sfaguc002 ?? '').trim()
  const docSeq = String(row.sfaguc005 ?? '').trim()
  Object.assign(rightFilter, { docNo, docSeq, itemNo: '', costCenter: '', costCenterName: '' })
  Object.assign(rightAppliedFilter, { docNo, docSeq, itemNo: '', costCenter: '', costCenterName: '' })
  // 2026-11-26 改为查库：双击主计划行直接按订单号+序号查 sfahuc_t 明细加载到右表
  // 2026-11-28 提速：lazyExtras 让右表先按主查询结果渲染，已排数量/品名/成本中心名后台并行补齐
  await loadScheduled(docNo || null, docSeq || null, { extraCond: {}, lazyExtras: true })
  // 2026-11-27 双击不需要编辑态：只要查到相关记录就展示右表；无记录不自动展开，避免空右表
  if (scheduledList.value.length) {
    if (rightCollapsed.value) rightCollapsed.value = false
    rightPage.value = 1
  }
}
let rightRowSeq = 0
const rightRowKey = (row) => {
  if (!row?._rid) row._rid = ++rightRowSeq
  return row._rid
}
// 2026-12-01 右表：工具栏条件过滤后再叠加表头筛选/排序，分页作用于最终可见结果
const rightDisplayList = computed(() => rightHdr.applyTo(filteredScheduledList.value))
const pagedScheduledList = computed(() => {
  const start = (rightPage.value - 1) * rightPageSize
  return rightDisplayList.value.slice(start, start + rightPageSize)
})
// 2026-12-01 右表同理：表头筛选/排序后回第 1 页，数据变少时钳制页码，避免空白页
watch(() => [rightHdr.filterCount.value, rightHdr.sortState.prop, rightHdr.sortState.order], () => { rightPage.value = 1 })
watch(rightDisplayList, (list) => {
  const pages = Math.max(1, Math.ceil(list.length / rightPageSize))
  if (rightPage.value > pages) rightPage.value = pages
})
const onRightPageChange = (p) => { rightPage.value = p }
// 分页后 el-table 的 sortable 只排当前页，故右表列统一 sortable="custom"，由这里对全量排序；
// 数值列按数字比较、日期列按 YYYY-MM-DD 前 10 位比较、空值恒排最后，与左表口径一致。
const RIGHT_NUMERIC_PROPS = new Set(['sfahucseq', 'sfahuc005', 'sfahuc011', 'sfahuc028', 'orderSchedulableQty', 'sfahuc016', 'sfahuc009', 'sfaa049', 'sfaa050', 'sfahuc026'])
const RIGHT_DATE_PROPS = new Set(['sfahuc006', 'sfahuc007', 'sfahuc022'])
const onRightSortChange = ({ prop, order }) => {
  if (!prop || !order) return // 取消排序保留当前顺序（右表是动态增删的，无法稳定还原原始顺序）
  const numeric = RIGHT_NUMERIC_PROPS.has(prop)
  const date = RIGHT_DATE_PROPS.has(prop)
  const factor = order === 'ascending' ? 1 : -1
  scheduledList.value = scheduledList.value.slice().sort((a, b) => {
    const va = a?.[prop]
    const vb = b?.[prop]
    const ea = va === '' || va === null || va === undefined
    const eb = vb === '' || vb === null || vb === undefined
    if (ea || eb) return ea && eb ? 0 : (ea ? 1 : -1)
    let cmp = 0
    if (numeric) {
      const na = Number(va)
      const nb = Number(vb)
      if (!isNaN(na) && !isNaN(nb)) cmp = na - nb
      else cmp = String(va).localeCompare(String(vb), 'zh-CN', { numeric: true })
    } else if (date) {
      cmp = String(va).trim().slice(0, 10).localeCompare(String(vb).trim().slice(0, 10))
    } else {
      cmp = String(va).localeCompare(String(vb), 'zh-CN', { numeric: true })
    }
    return cmp * factor
  })
  rightPage.value = 1 // 排序后回到第 1 页，避免停留在越界页显示空白
}

/** 未出货订单明细表（最左侧 /queryUnfinishedOrders） */
const unfinishedList = ref([])
const unfinishedLoading = ref(false)
// 左表前端分页：数据仍全量加载（勾选/批量展开/行点击都基于全量 unfinishedList），仅表格显示当前页。
// 默认每页 50 行（用户 2026-11-24 改为 50）；查询返回新数据时重置到第 1 页。
// 注意：分页后 el-table 的 sortable 只能排当前页，故左表列统一用 sortable="custom"，
// 在 onUnfinishedSortChange 里对全量数据排序；unfinishedRawList 保存原始顺序供取消排序时还原。
const unfinishedPage = ref(1)
const unfinishedPageSize = 50
const unfinishedRawList = ref([])
const pagedUnfinishedList = computed(() => {
  const start = (unfinishedPage.value - 1) * unfinishedPageSize
  return unfinishedList.value.slice(start, start + unfinishedPageSize)
})
const onUnfinishedPageChange = (p) => { unfinishedPage.value = p }
const setUnfinishedList = (list) => {
  const arr = Array.isArray(list) ? list : []
  // 2026-11-28 用户口径：主计划档已排过的订单（订单号+订单序号）不再显示在左表，
  // 三个来源（订单/备单/期初）都经过本统一入口，一次建集合后过滤（同一批行对象，编辑仍同步）
  const planned = plannedOrderPairSet()
  const visible = arr.filter(r => {
    const no = String(r?.xmdddocno ?? '').trim()
    const seq = String(r?.xmddseq ?? '').trim()
    return !(no && seq && planned.has(`${no}||${seq}`))
  })
  unfinishedRawList.value = visible.slice() // 保留后端返回的原始顺序
  unfinishedList.value = visible
  unfinishedPage.value = 1
}
// 左表数值列与日期列：数值按数字比较避免 '100' < '99'，日期按 YYYY-MM-DD 字符串前 10 位比较，
// 其余列按中文 localeCompare（numeric:true 让 'A2' 排在 'A10' 前）；空值无论升降序都排最后。
const UNFINISHED_NUMERIC_PROPS = new Set(['xmddseq', 'xmdd006', 'xmdd014', 'undqty', 'wgrkqty', 'wwrkqty'])
const UNFINISHED_DATE_PROPS = new Set(['xmdd011', 'xmdadocdt', 'xmdaud002', 'xmdacnfdt'])
const unfinishedEmpty = (v) => v === '' || v === null || v === undefined
const onUnfinishedSortChange = ({ prop, order }) => {
  if (!prop || !order) {
    unfinishedList.value = unfinishedRawList.value.slice()
  } else {
    const numeric = UNFINISHED_NUMERIC_PROPS.has(prop)
    const date = UNFINISHED_DATE_PROPS.has(prop)
    const factor = order === 'ascending' ? 1 : -1
    const list = unfinishedList.value.slice().sort((a, b) => {
      const va = a?.[prop]
      const vb = b?.[prop]
      const ea = unfinishedEmpty(va)
      const eb = unfinishedEmpty(vb)
      if (ea || eb) return ea && eb ? 0 : (ea ? 1 : -1) // 空值恒排最后，不受升降序影响
      let cmp = 0
      if (numeric) {
        const na = Number(va)
        const nb = Number(vb)
        if (!isNaN(na) && !isNaN(nb)) cmp = na - nb
        else cmp = String(va).localeCompare(String(vb), 'zh-CN', { numeric: true })
      } else if (date) {
        const da = va instanceof Date ? va.toISOString().slice(0, 10) : String(va).trim().slice(0, 10)
        const db = vb instanceof Date ? vb.toISOString().slice(0, 10) : String(vb).trim().slice(0, 10)
        cmp = da.localeCompare(db)
      } else {
        cmp = String(va).localeCompare(String(vb), 'zh-CN', { numeric: true })
      }
      return cmp * factor
    })
    unfinishedList.value = list
  }
  unfinishedPage.value = 1 // 排序后回到第 1 页，避免停留在越界页显示空白
}
/** 左表数据来源：order=订单(xmdd_t) / backup=备单(psab_t，未结案且有未交量) / opening=期初(表 K) */
const orderSource = ref('order')
const unfinishedTableRef = ref(null)
const unfinishedTableHeight = ref(300)
/** 期初 Excel 导入 / 批量展开处理状态 */
const openingFileRef = ref(null)
const importingOpening = ref(false)
const batching = ref(false)
const batchProgress = reactive({ visible: false, percent: 0, text: '', title: '' })

// ===== 2026-12-02 主计划排程批处理：后端异步任务 + 进度轮询 + 协作式终止 =====
const batchSubmitting = ref(false)
const batchCancelling = ref(false)
const batchTaskDialog = reactive({
  visible: false, taskId: '', progress: 0, status: '', stage: '', result: '',
  elapsedMs: 0, cancelable: false, oaRequestId: '', percent: 0, progressStatus: undefined
})
let batchPollTimer = null
const currentUserAccount = () => localStorage.getItem('userAccount') || ''
const currentUserName = () => {
  try { return localStorage.getItem('USER_NAME') || JSON.parse(localStorage.getItem('deptInfo') || '{}').userName || currentUserAccount() }
  catch { return currentUserAccount() }
}
const currentDeptNo = () => {
  try { return JSON.parse(localStorage.getItem('deptInfo') || '{}').deptNo || '' } catch { return '' }
}
const formatBatchElapsed = (ms) => {
  const sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000))
  return sec < 60 ? `${sec} 秒` : `${Math.floor(sec / 60)} 分 ${sec % 60} 秒`
}
/**
 * 后端状态 → 进度条显示：终止/失败用异常色，完成用成功色。
 * 2026-12-07：percent 口径改为与销售预测后台进度完全一致（直接取后端 progress），
 * 不再人为压到 99%，这样按钮上的百分比/进度条与弹窗、与其他页面看到的是同一个数。
 */
const applyBatchTaskData = (d) => {
  batchTaskDialog.taskId = d.taskId || batchTaskDialog.taskId
  batchTaskDialog.progress = Number(d.progress ?? 0)
  batchTaskDialog.status = d.status || ''
  batchTaskDialog.stage = d.stage || ''
  batchTaskDialog.result = d.result || ''
  batchTaskDialog.elapsedMs = Number(d.elapsedMs || 0)
  batchTaskDialog.oaRequestId = d.oaRequestId || ''
  batchTaskDialog.cancelable = !!d.cancelable
  if (d.status === 'cancelled' || d.status === 'failed') {
    batchTaskDialog.percent = 100; batchTaskDialog.progressStatus = 'exception'
  } else {
    batchTaskDialog.percent = batchTaskDialog.progress
    batchTaskDialog.progressStatus = d.status === 'done' ? 'success' : undefined
  }
}
const stopBatchPoll = () => { if (batchPollTimer) { clearInterval(batchPollTimer); batchPollTimer = null } }
const startBatchPoll = () => {
  if (batchPollTimer) return
  batchPollTimer = setInterval(async () => {
    try {
      const res = await queryMainPlanBatchProgress({ taskId: batchTaskDialog.taskId, userid: currentUserAccount() })
      const d = res.data || {}
      if (d.success) applyBatchTaskData(d)
      if (['done', 'cancelled', 'failed'].includes(d.status || batchTaskDialog.status)) {
        stopBatchPoll()
        if (d.status === 'done') {
          ElMessage.success('主计划排程批处理已完成' + (d.result ? '：' + d.result : ''))
        } else if (d.status === 'failed') {
          ElMessage.error('主计划排程批处理失败：' + (d.result || '请打开进度窗口查看原因'))
        } else if (d.status === 'cancelled') {
          ElMessage.warning('主计划排程批处理已终止')
        }
        loadPlanList(buildPlanQueryCond())
      }
    } catch (e) {
      // 网络抖动不停止轮询
    }
  }, 2000)
}
/** 提交：只发勾选行的业务键与主表日期，展开/调整/保存/OA 全在后端线程完成 */
const onSubmitBatchProcess = async () => {
  const selected = planSelectedRows.value
  if (!selected.length) {
    ElMessage.warning('请先在「主计划排程档」勾选要批处理的行')
    return
  }
  const unsaved = selected.filter(r => !r._saved)
  if (unsaved.length) {
    ElMessage.warning(`勾选的 ${unsaved.length} 行主计划尚未保存，请先保存再勾选`)
    return
  }
  try {
    await ElMessageBox.confirm(
      `将把选中的 ${selected.length} 行提交到后端，自动执行「批量展开 → 自动调整适配生产日期 → 保存 → 推送 OA」。提交后无需停留在本页面，可随时打开「批处理进度」查看或终止。是否提交？`,
      '主计划排程批处理',
      { confirmButtonText: '提交', cancelButtonText: '取消', type: 'warning' }
    )
  } catch (e) { return }
  const orders = selected.map(r => ({
    orderNo: r.sfaguc002, orderSeq: r.sfaguc005, itemNo: r.sfaguc006,
    startDate: r.sfaguc009, endDate: r.sfaguc010, planDate: r.sfaguc013,
    deliveryDate: r.sfaguc011 // 订单交期（保留字段）
  }))
  batchSubmitting.value = true
  try {
    const res = await submitMainPlanBatch({
      userid: currentUserAccount(),
      userName: currentUserName(),
      deptNo: currentDeptNo(),
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      x_flag: form.hidePhantom ? 'N' : 'Y',
      orders
    })
    if (res.data?.success !== true) {
      ElMessage.error(res.data?.message || '批处理提交失败')
      return
    }
    applyBatchTaskData({ taskId: res.data.taskId, progress: 0, status: 'queued', stage: '任务已提交，等待执行', result: '', cancelable: false })
    batchTaskDialog.visible = true
    startBatchPoll()
    ElMessage.success('批处理已提交，任务号 ' + res.data.taskId)
  } catch (e) {
    ElMessage.error('批处理提交失败：' + (e.response?.data?.message || e.message))
  } finally {
    batchSubmitting.value = false
  }
}
/** 终止：后端只置标记，在阶段边界退出，不会把当前正在写的半批数据回滚成未知状态 */
const onCancelBatchProcess = async () => {
  if (!batchTaskDialog.taskId) return
  try {
    await ElMessageBox.confirm('确认终止该批处理任务？已完成的阶段不会回滚，剩余阶段将不再执行。', '终止批处理', { type: 'warning' })
  } catch (e) { return }
  batchCancelling.value = true
  try {
    const res = await cancelMainPlanBatch({ taskId: batchTaskDialog.taskId })
    if (res.data?.success) {
      ElMessage.success(res.data.message || '已发送终止指令')
      const p = await queryMainPlanBatchProgress({ taskId: batchTaskDialog.taskId, userid: currentUserAccount() })
      if (p.data?.success) applyBatchTaskData(p.data)
    } else {
      ElMessage.warning(res.data?.message || '终止失败')
    }
  } catch (e) {
    ElMessage.warning('终止请求失败：' + (e.response?.data?.message || e.message))
  } finally {
    batchCancelling.value = false
  }
}
/** 重新打开页面：若当前账号还有运行中的任务，自动恢复进度窗口并继续轮询 */
const resumeLatestBatchTask = async () => {
  try {
    const res = await queryLatestMainPlanBatch({ userid: currentUserAccount(), ent: form.enterpriseCode || '60' })
    const d = res.data || {}
    if (!d.success || !d.taskId) return
    applyBatchTaskData(d)
    if (d.status === 'running' || d.status === 'queued') {
      batchTaskDialog.visible = true
      startBatchPoll()
    }
  } catch (e) {
    // 恢复失败不影响页面正常使用
  }
}
// 2026-12-01 进度条平滑优化：percent 为显示值，_bpTarget 为目标值，rAF 每帧向目标插值追赶，
// 消除 setBatchProgress 直接赋值导致的瞬间跳变（如 2% → 35%）。
let _bpTarget = 0
let _bpRaf = null
const _bpCancelRaf = () => { if (_bpRaf) { cancelAnimationFrame(_bpRaf); _bpRaf = null } }
const _bpTick = () => {
  const cur = batchProgress.percent
  const diff = _bpTarget - cur
  if (Math.abs(diff) < 0.3) {
    batchProgress.percent = _bpTarget
    _bpRaf = null
    return
  }
  // 每帧追赶剩余距离的 12%，最小步长 0.4%（保证即使剩余很小也在动，不卡死）
  const step = Math.max(0.4, diff * 0.12)
  batchProgress.percent = Math.min(_bpTarget, cur + step)
  _bpRaf = requestAnimationFrame(_bpTick)
}
/** 设目标进度 + 文案；百分比单调不回退，rAF 平滑追赶 */
const setBatchProgress = (percent, text) => {
  if (percent > _bpTarget) _bpTarget = percent
  if (text != null) batchProgress.text = text
  if (!_bpRaf) _bpRaf = requestAnimationFrame(_bpTick)
}
/**
 * 等待期软爬升：在长耗时请求（如后端 BOM 展开）等待期间，缓慢把进度推高到 maxPercent，
 * 避免进度条长时间停在某个值不动。返回 cancel 函数，请求返回后调用取消。
 * @param {number} maxPercent 爬升上限（到达后停住，给后续阶段留空间）
 * @param {number} perSecond 每秒爬升百分比
 */
const startProgressClimb = (maxPercent, perSecond = 12) => {
  _bpCancelRaf()
  let last = performance.now()
  const id = setInterval(() => {
    const now = performance.now()
    const dt = (now - last) / 1000
    last = now
    if (_bpTarget < maxPercent) {
      _bpTarget = Math.min(maxPercent, _bpTarget + perSecond * dt)
      // 直接推 display，不走 rAF（已 cancel），保持实时感
      batchProgress.percent = Math.min(maxPercent, batchProgress.percent + perSecond * dt)
    }
  }, 80)
  return () => { clearInterval(id) }
}
/**
 * 保存进度条（用户 2026-11-20 口径：记录多时保存很慢，需给进度反馈）。
 * 保存是一次整体 POST，前端拿不到后端内部进度，故采用「阶段百分比 + 等待期缓慢爬升」：
 *   saveProgressTimer 每 400ms 把百分比往当前阶段上限逼近（永远到不了 100，留给用户看到在处理中）；
 *   每次进入新阶段用 setSaveStage 抬高下限并更新文案；保存成功后 finishSaveProgress 一步到 100 并关闭。
 * 注意：爬升下限用 Math.max 单调不回退（批量展开复用同一弹窗时也不会倒退）。
 */
const saveProgressTimer = ref(null)
const stopSaveProgress = () => {
  if (saveProgressTimer.value) { clearInterval(saveProgressTimer.value); saveProgressTimer.value = null }
}
const startSaveProgress = () => {
  stopSaveProgress()
  batchProgress.visible = true
  batchProgress.title = '保存排程'
  batchProgress.percent = 3
  batchProgress.text = '准备保存...'
  saveProgressTimer.value = setInterval(() => {
    if (batchProgress.percent < 88) {
      // 越接近上限爬得越慢，营造真实进度感；上限 88，剩余留给后端返回后的刷新阶段
      batchProgress.percent = Math.min(88, batchProgress.percent + Math.max(1, (88 - batchProgress.percent) * 0.12))
    }
  }, 400)
}
const setSaveStage = (minPercent, text) => {
  batchProgress.percent = Math.max(batchProgress.percent, minPercent)
  batchProgress.text = text
}
const finishSaveProgress = (text) => {
  stopSaveProgress()
  batchProgress.percent = 100
  batchProgress.text = text
  setTimeout(() => { batchProgress.visible = false }, 900)
}
const failSaveProgress = () => {
  stopSaveProgress()
  batchProgress.visible = false
}
/** 左表勾选项（批量展开用）：行唯一键 = 订单号||序号||品号 */
const unfinishedCheckedIds = ref(new Set())
const unfinishedRowKey = (row) => `${row?.xmdddocno ?? ''}||${row?.xmddseq ?? ''}||${row?.xmdd001 ?? ''}`
const allUnfinishedChecked = computed(() =>
  unfinishedList.value.length > 0 && unfinishedList.value.every(r => unfinishedCheckedIds.value.has(unfinishedRowKey(r)))
)
const onToggleAllUnfinished = (val) => {
  unfinishedCheckedIds.value = val ? new Set(unfinishedList.value.map(unfinishedRowKey)) : new Set()
}
const onToggleUnfinishedRow = (row, val) => {
  const next = new Set(unfinishedCheckedIds.value)
  const k = unfinishedRowKey(row)
  if (val) next.add(k)
  else next.delete(k)
  unfinishedCheckedIds.value = next
}
/** 最左侧面板宽度像素值 */
const unfinishedWidth = ref(420)
const draggingUnfinished = ref(false)
/** 主计划排程档面板宽度像素值 / 折叠状态 / 拖拽中标记（2026-11-25 新增） */
const planWidth = ref(760) // 2026-11-25 加查询框和「从订单获取」按钮后加宽
const planCollapsed = ref(false)
const draggingPlan = ref(false)
/** 当前在左侧未出货订单表选中的订单（仅用于查询与保存后回查，不回填到单头） */
const selectedOrderNo = ref('')
const selectedOrderSeq = ref('')

/** 左右面板可拖动分隔条：左侧宽度像素值 + 容器 ref */
const leftWidth = ref(700)
const tablesWrapRef = ref(null)
const dragging = ref(false)
/** 用户是否手动拖过 中间/右表 分隔条：拖过则展开右表时保留其调好的宽度 */
let leftWidthDragged = false

/** 折叠窄条宽度（2026-11-26 用户口径改为 5px）：宽度计算里代替散落的魔法数 26，CSS 也用同值 */
const COLLAPSED_STRIP_W = 5
/** 三表折叠：用 v-show 而非 v-if，表格实例始终挂载，保证三表联动、选中态、高度测量不受影响。
 *  2026-11-26 用户口径：默认隐藏最左侧「未交订单」表（折叠为窄条，点窄条或单头「显示订单」可展开）；
 *  中间 BOM 工单表与右侧排程明细同样默认折叠，主计划排程档默认展开。 */
const unfinishedCollapsed = ref(true)
const middleCollapsed = ref(true)
const rightCollapsed = ref(true)
/** 只有左表可见时铺满剩余宽度（其余折叠窄条之外的空间）；展开其它表后恢复可拖拽宽度 */
const unfinishedPanelStyle = computed(() => {
  if (middleCollapsed.value && rightCollapsed.value && planCollapsed.value) return { flex: '1 1 0%', width: 'auto' }
  return { width: unfinishedWidth.value + 'px' }
})
/** 主计划排程档面板宽度：
 *  默认状态（仅主计划可见，左表/BOM/右表均折叠）→ 主计划铺满剩余宽度，避免宽屏右侧留白；
 *  左表+主计划同时可见（BOM/右表折叠）时也铺满；其余情况固定可拖拽宽度。 */
const planPanelStyle = computed(() => {
  const onlyPlanVisible = unfinishedCollapsed.value && middleCollapsed.value && rightCollapsed.value
  const defaultTwoPanels = !unfinishedCollapsed.value && !planCollapsed.value && middleCollapsed.value && rightCollapsed.value
  if (onlyPlanVisible || defaultTwoPanels) return { flex: '1 1 0%', width: 'auto' }
  return { width: planWidth.value + 'px' }
})
/** 中间 BOM 表宽度策略：
 *  - 右表可见：固定宽度 leftWidth，右表 flex:1 吸收剩余 → 拖分隔条可精确调整两表边界
 *  - 右表隐藏：铺满全部剩余空间 */
const leftPanelStyle = computed(() => {
  if (!rightCollapsed.value) return { width: leftWidth.value + 'px' }
  return { flex: '1 1 0%', width: 'auto' }
})
const toggleUnfinished = () => { unfinishedCollapsed.value = !unfinishedCollapsed.value }
const togglePlan = () => { planCollapsed.value = !planCollapsed.value }
const toggleMiddle = () => { middleCollapsed.value = !middleCollapsed.value }
/** 展开右表：首次给中间 2/3、右表 1/3；用户拖过分隔条则保留其拖好的宽度 */
const toggleRight = () => {
  if (rightCollapsed.value) {
    const wrap = tablesWrapRef.value
    if (wrap) {
      const leftUsed = unfinishedCollapsed.value ? COLLAPSED_STRIP_W : unfinishedWidth.value
      const leftSplit = unfinishedCollapsed.value ? 0 : 6
      // 2026-11-25：主计划面板占据的宽度也要从可用空间里扣除，避免展开右表后总宽溢出
      const planUsed = planCollapsed.value ? COLLAPSED_STRIP_W : planWidth.value
      const planSplit = planCollapsed.value ? 0 : 6
      const avail = Math.max(0, wrap.clientWidth - leftUsed - leftSplit - planUsed - planSplit - 6)
      if (leftWidthDragged) {
        // 保留用户拖好的宽度，仅限制在容器可用范围内（不再为右表保留最小宽度）
        leftWidth.value = Math.max(0, Math.min(leftWidth.value, avail))
      } else {
        leftWidth.value = Math.round(avail * 2 / 3)
      }
    }
    rightCollapsed.value = false
  } else {
    rightCollapsed.value = true
  }
}

const startDrag = (e) => {
  dragging.value = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  document.addEventListener('mousemove', onDrag)
  document.addEventListener('mouseup', stopDrag)
  e.preventDefault()
}
const onDrag = (e) => {
  if (!dragging.value) return
  // 以中间 BOM 表自身的左边缘为基准计算新宽度，分隔条才能精确跟随鼠标。
  // （若以容器左边缘为基准会偏移「最左侧面板宽+分隔条」，表现为拖不动）
  const midEl = tableRef.value?.$el?.parentElement
  if (!midEl) return
  // 下限 0：可一直拖到最左或最右，不做任何宽度限制
  const w = Math.min(Math.max(e.clientX - midEl.getBoundingClientRect().left, 0), maxLeftWidth())
  leftWidth.value = w
  leftWidthDragged = true
}
const stopDrag = () => {
  dragging.value = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  document.removeEventListener('mousemove', onDrag)
  document.removeEventListener('mouseup', stopDrag)
}

/** 组件卸载时清理拖拽监听，避免内存泄漏 */
onBeforeUnmount(() => {
  stopDrag()
  stopDragUnfinished()
  stopDragPlan()
})

/** 测量左右两个 table 容器高度，绑定给 el-table 的 height，
 *  这样横向滚动条固定在可视区底部、竖向滚动时也能横向滚动 */
let ro = null
const measureTableHeight = () => {
  // 面板折叠(display:none)时容器 clientHeight 为 0，此时沿用上一次高度，
  // 避免展开瞬间表格塌陷（展开后 ResizeObserver 会再次触发并恢复正确高度）
  const apply = (targetRef, el) => {
    if (!el || !el.parentElement) return
    const h = el.parentElement.clientHeight
    if (h > 0) targetRef.value = h
  }
  apply(tableHeight, tableRef.value?.$el)
  apply(rightTableHeight, rightTableRef.value?.$el)
  apply(unfinishedTableHeight, unfinishedTableRef.value?.$el)
  apply(planTableHeight, planTableRef.value?.$el)
  // 主计划表底部有分页条（约 40px）+ 顶部工具栏两行（56px），表格高度扣掉避免溢出
  if (planTableHeight.value > 96) planTableHeight.value -= 96
  // 左表顶部工具栏（2026-12-01 起四行 112px）+ 底部分页条（约 40px），表格高度扣掉避免溢出遮挡
  if (unfinishedTableHeight.value > 152) unfinishedTableHeight.value -= 152
  // 右表顶部工具栏（28px）+ 查询条件区（32px）+ 底部分页条（约 40px），扣掉避免溢出遮挡
  if (rightTableHeight.value > 100) rightTableHeight.value -= 100
}
/** 中间 BOM 表允许拖到的最大宽度：容器剩余空间。
 *  不再为右表保留最小宽度，向右可一直拖到底（右表随之收窄） */
const maxLeftWidth = () => {
  const wrap = tablesWrapRef.value
  if (!wrap) return leftWidth.value
  const leftUsed = unfinishedCollapsed.value ? COLLAPSED_STRIP_W : unfinishedWidth.value
  const leftSplit = unfinishedCollapsed.value ? 0 : 6
  const planUsed = planCollapsed.value ? COLLAPSED_STRIP_W : planWidth.value
  const planSplit = planCollapsed.value ? 0 : 6
  return Math.max(0, wrap.clientWidth - 6 - leftUsed - leftSplit - planUsed - planSplit)
}

/** 最左侧面板拖拽：调整其宽度（unfinishedWidth） */
const startDragUnfinished = (e) => {
  draggingUnfinished.value = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  document.addEventListener('mousemove', onDragUnfinished)
  document.addEventListener('mouseup', stopDragUnfinished)
  e.preventDefault()
}
const onDragUnfinished = (e) => {
  if (!draggingUnfinished.value) return
  const wrap = tablesWrapRef.value
  if (!wrap) return
  const rect = wrap.getBoundingClientRect()
  // 下限 0：可一直拖到最左，不做任何宽度限制
  const w = Math.min(Math.max(e.clientX - rect.left, 0), maxUnfinishedWidth())
  unfinishedWidth.value = w
}
const stopDragUnfinished = () => {
  draggingUnfinished.value = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  document.removeEventListener('mousemove', onDragUnfinished)
  document.removeEventListener('mouseup', stopDragUnfinished)
}
/** 最左侧面板宽度允许的最大值：容器剩余空间。
 *  不再为中间表/右表保留最小宽度，可一直向右拖到底 */
const maxUnfinishedWidth = () => {
  const wrap = tablesWrapRef.value
  if (!wrap) return unfinishedWidth.value
  return Math.max(0, wrap.clientWidth - 6)
}

/** 主计划面板拖拽：调整 planWidth（以容器左边缘为基准，扣掉左表已占宽度） */
const startDragPlan = (e) => {
  draggingPlan.value = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  document.addEventListener('mousemove', onDragPlan)
  document.addEventListener('mouseup', stopDragPlan)
  e.preventDefault()
}
const onDragPlan = (e) => {
  if (!draggingPlan.value) return
  const wrap = tablesWrapRef.value
  if (!wrap) return
  const rect = wrap.getBoundingClientRect()
  const leftUsed = unfinishedCollapsed.value ? COLLAPSED_STRIP_W : unfinishedWidth.value
  const leftSplit = unfinishedCollapsed.value ? 0 : 6
  // 2026-12-01 拖动上限要扣除中间 BOM 表和右表占用的宽度，避免把后面的表挤没；
  // 仅主计划+右表可见时，这条分隔条就是两表边界（右表保留 220px 最小宽度）
  const middleUsed = middleCollapsed.value ? 0 : leftWidth.value
  const middleSplit = middleCollapsed.value ? 0 : 6
  const rightReserve = rightCollapsed.value ? 6 : 220
  const maxPlan = Math.max(150, wrap.clientWidth - leftUsed - leftSplit - middleUsed - middleSplit - rightReserve)
  planWidth.value = Math.min(Math.max(e.clientX - rect.left - leftUsed - leftSplit, 100), maxPlan)
}
const stopDragPlan = () => {
  draggingPlan.value = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  document.removeEventListener('mousemove', onDragPlan)
  document.removeEventListener('mouseup', stopDragPlan)
}

/** 首次加载：左明细表直接设为最大宽度 */
const initLeftWidth = () => {
  leftWidth.value = maxLeftWidth()
}

/** 2026-12-01 列头设置菜单：点击别处自动关闭 */
const onHdrMenuDocClick = (e) => {
  if (e.target?.closest?.('.hdr-colmenu')) return
  planHdr.menu.show = false
  rightHdr.menu.show = false
}
onMounted(async () => {
  await nextTick()
  // 表头拖拽：DOM 渲染后绑定；设置变更（显隐/冻结/换序）后由 composable 内部自动重绑
  planHdr.bindDrag()
  rightHdr.bindDrag()
  document.addEventListener('click', onHdrMenuDocClick)
  initLeftWidth()
  measureTableHeight()
  ensureDeptNameMap() // 左表「生产部门」下拉选项（2026-11-28 从单头移到左表表头）
  loadPlanQueryOptions() // 2026-11-27：主计划查询的成本中心/生产部门下拉
  loadPlanOrderOptions() // 2026-11-28：主计划「订单号」下拉数据（订单号+品号明细，行内/查询条均按品号前端过滤）
  // 2026-11-27：不再默认查全部，按 planQuery 默认条件（排程日期今天~+7天）加载主计划档
  loadPlanList(buildPlanQueryCond())
  ro = new ResizeObserver(() => measureTableHeight())
  const leftParent = tableRef.value?.$el?.parentElement
  const rightParent = rightTableRef.value?.$el?.parentElement
  const unfParent = unfinishedTableRef.value?.$el?.parentElement
  const planParent = planTableRef.value?.$el?.parentElement
  if (leftParent) ro.observe(leftParent)
  if (rightParent) ro.observe(rightParent)
  if (unfParent) ro.observe(unfParent)
  if (planParent) ro.observe(planParent)
  // 右键菜单：点击别处 / 滚动 / Esc 均关闭
  document.addEventListener('click', closeCtxMenu)
  window.addEventListener('scroll', closeCtxMenu, true)
  document.addEventListener('keydown', onEscClose)
  // 2026-12-02：重新打开页面时恢复仍在执行的批处理任务进度（后端任务不随页面关闭而中断）
  resumeLatestBatchTask()
})
onBeforeUnmount(() => {
  if (ro) ro.disconnect()
  document.removeEventListener('click', onHdrMenuDocClick)
  document.removeEventListener('click', closeCtxMenu)
  window.removeEventListener('scroll', closeCtxMenu, true)
  document.removeEventListener('keydown', onEscClose)
  // 清理轮询定时器，避免组件销毁后仍请求
  stopBatchPoll()
})

/** 工单状态码 sfaastus → 中文；未匹配时原样返回 */
const mapWorkOrderStatus = (sfaastus) => {
  const code = (sfaastus ?? '').toString().trim()
  if (!code) return ''
  return WORK_ORDER_STATUS_MAP[code] ?? code
}

/** 品号 → UPPH 缓存，避免重复请求 */
const upphCache = {}
/** 按品号批量调 /queryItemBasicInfoBatch 取 UPPH（一次请求所有品号）。
 *  仅用于 BOM 展开节点：后端按 imae_t.imae051 标准工时算 UPPH；
 *  主计划 UPPH 已改为 ecba_t.ecbaua050，不走这里。比前端 N 次单请求快得多。*/
const fillUpph = async (rows) => {
  const targets = rows.filter(r => r.itemNo && (r.upph === undefined || r.upph === null || r.upph === ''))
  if (targets.length === 0) return
  // 去重 + 过滤已缓存
  const itemNos = [...new Set(targets.map(r => r.itemNo))].filter(n => upphCache[n] === undefined)
  if (itemNos.length === 0) {
    targets.forEach(r => { r.upph = upphCache[r.itemNo] ?? '' })
    return
  }
  try {
    // 分批：每次 ≤ 200 个，避免 IN 子句过长
    const BATCH = 200
    for (let bi = 0; bi < itemNos.length; bi += BATCH) {
      const chunk = itemNos.slice(bi, bi + BATCH)
      const res = await queryItemBasicInfoBatch({ items: chunk })
      const data = res.data?.data ?? []
      for (const rec of data) {
        const no = String(rec.imae001 ?? '').trim()
        if (no) upphCache[no] = rec.upph ?? rec.UPPH ?? ''
      }
      // 后端未返回的品号缓存为空（避免每次都查）
      for (const no of chunk) {
        if (upphCache[no] === undefined) upphCache[no] = ''
      }
    }
  } catch (e) {
    // 批量接口失败则逐个兜底（只有第一次会触发）
    console.warn('[fillUpph] 批量请求失败，降级逐品号查询:', e?.message)
    for (const no of itemNos) {
      try {
        const res = await queryItemBasicInfo(no)
        const rec = res.data?.data?.[0] ?? {}
        upphCache[no] = rec.UPPH ?? rec.upph ?? ''
      } catch { upphCache[no] = '' }
    }
  }
  targets.forEach(r => { r.upph = upphCache[r.itemNo] ?? '' })
}

/** 工单明细数据（单身） */
// 已移除独立工单明细卡：/queryOrderBom 已在每个 BOM 节点带出 sfaa* 字段。

/** 为树节点生成唯一 id,便于 el-table 树形展开 */
const addTreeIds = (nodes) => {
  return (nodes || []).map(node => {
    treeSeq += 1
    return { ...node, id: `tree-${treeSeq}`, children: addTreeIds(node.children) }
  })
}

/** 数值格式化:去除多余小数位与尾随零 */
const formatQty = (row, column, cellValue) => {
  if (cellValue === undefined || cellValue === null || cellValue === '') return ''
  return Number(Number(cellValue).toFixed(6)).toString()
}

/** 右侧明细表数值列排序：按数字比较（空值排最后） */
const numSort = (a, b) => {
  const na = Number(a)
  const nb = Number(b)
  const ea = a === '' || a === null || a === undefined || isNaN(na)
  const eb = b === '' || b === null || b === undefined || isNaN(nb)
  if (ea && eb) return 0
  if (ea) return 1
  if (eb) return -1
  return na - nb
}

/** 状态码 sfaastus → 中文（与车间排程一致：F=已发放 / C=已结案 等） */
const formatStatus = (row, column, cellValue) => {
  if (!cellValue) return ''
  return WORK_ORDER_STATUS_MAP[cellValue] ?? cellValue
}

/** 补货策略 imaf013：1=采购件 / 2=自制件 / 3=委外件 */
const MAKE_TYPE_MAP = { '1': '采购件', '2': '自制件', '3': '委外件' }
const formatMakeType = (row, column, cellValue) => {
  if (!cellValue) return ''
  return MAKE_TYPE_MAP[cellValue] ?? cellValue
}

/** 是否已结案（成本结案 / 已结案）：用于行高亮与日期只读。
 * 兼容后端返回字母代码 M/C 以及已映射过的中文"成本结案"/"已结案"。 */
const CLOSED_STATUS_CODES = new Set(['M', 'C'])
const CLOSED_STATUS_NAMES = new Set(['成本结案', '已结案'])
const isClosed = (row) => {
  const raw = (row?.sfaastus ?? '').toString().trim()
  if (!raw) return false
  if (CLOSED_STATUS_CODES.has(raw)) return true
  if (CLOSED_STATUS_NAMES.has(raw)) return true
  // 也兼容形如"成本结案(已审核)"这种带后缀的情况
  return /^(成本结案|已结案)/.test(raw)
}

/** 日期格式化 YYYY-MM-DD（空则留空） */
const formatDate = (row, column, cellValue) => {
  if (!cellValue) return ''
  const s = String(cellValue).trim()
  // 后端可能是 datetime，截取前 10 位
  return s.length >= 10 ? s.slice(0, 10) : s
}

/** 把后端 datetime（2026-12-25 00:00:00）截取为 YYYY-MM-DD，空值返回空串 */
const toDateStr = (v) => {
  if (!v) return ''
  const s = String(v).trim()
  return s.length >= 10 ? s.slice(0, 10) : s
}

/** 归一化为日期时间型 YYYY-MM-DD HH:mm:ss（sfahuc006/007 后端为 datetime）：
 *  已是完整 datetime 取前 19 位；只有日期则补 00:00:00 */
const toDateTimeStr = (v) => {
  if (!v) return ''
  const s = String(v).trim()
  if (s.length >= 19) return s.slice(0, 19)
  if (s.length === 10) return `${s} 00:00:00`
  return s
}

/** 解析 YYYY-MM-DD 为本地 Date */
const parseYMDDate = (s) => {
  if (!s) return null
  const [y, m, d] = String(s).split('-').map(Number)
  if (!y || !m || !d) return null
  return new Date(y, m - 1, d)
}
/** Date → YYYY-MM-DD */
const formatYMDDate = (d) => {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
/** 显示列头用 YYYY/M/D（与车间排程示例图一致） */
const formatDateColLabel = (date) => {
  if (!date) return ''
  const [y, m, d] = String(date).split('-')
  return `${parseInt(y, 10)}/${parseInt(m, 10)}/${parseInt(d, 10)}`
}
/** 周几中文（一/二/.../日） */
const weekdayOf = (date) => {
  if (!date) return ''
  const d = parseYMDDate(date)
  if (!d) return ''
  return ['日', '一', '二', '三', '四', '五', '六'][d.getDay()]
}

/** 遍历整棵树（含子节点）收集所有节点 */
const walkBomTree = (rows, cb) => {
  if (!Array.isArray(rows)) return
  for (const r of rows) {
    cb(r)
    if (Array.isArray(r?.children) && r.children.length) walkBomTree(r.children, cb)
  }
}

/** 左侧 BOM 树动态日期列：取整棵树中所有节点的 预计开工~预计完工 的并集 */
const bomDateColumns = computed(() => {
  if (!bomTree.value?.length) return []
  let minDate = ''
  let maxDate = ''
  walkBomTree(bomTree.value, (r) => {
    const start = toDateStr(r?.sfaa019)
    const end = toDateStr(r?.sfaa020)
    if (start && (!minDate || start < minDate)) minDate = start
    if (end && (!maxDate || end > maxDate)) maxDate = end
  })
  if (!minDate || !maxDate) return []
  const cols = []
  const cur = parseYMDDate(minDate)
  const last = parseYMDDate(maxDate)
  while (cur && last && cur.getTime() <= last.getTime()) {
    cols.push(formatYMDDate(cur))
    cur.setDate(cur.getDate() + 1)
  }
  return cols
})

/** 判断某行某日期是否处于该行的预计开工~预计完工区间内（仅含工单节点） */
const isBomInDateRange = (row, date) => {
  if (!row?.sfaadocno) return false
  const start = toDateStr(row.sfaa019)
  const end = toDateStr(row.sfaa020)
  return !!(start && end && date >= start && date <= end)
}

/** 获取某行某天计划数量，未填写时显示 0 */
const getBomDateValue = (row, date) => {
  if (!row.bomDailyPlan) row.bomDailyPlan = {}
  if (row.bomDailyPlan[date] === undefined || row.bomDailyPlan[date] === null || row.bomDailyPlan[date] === '') {
    row.bomDailyPlan[date] = 0
  }
  return row.bomDailyPlan[date]
}

/** 写入某行某天计划数量（输入为数字或数字字符串） */
const setBomDateValue = (row, date, v) => {
  if (!row.bomDailyPlan) row.bomDailyPlan = {}
  const num = Number(v)
  row.bomDailyPlan[date] = isNaN(num) ? 0 : num
}

/** 左侧某行是否已在右侧排程表中存在
 *  匹配条件：订单号 + 订单序号 + 品号（左侧树形目录品号 == 右侧 sfahuc002） */
const isScheduledRow = (row) => {
  const key = `${row?.['订单号'] ?? ''}||${row?.['订单序号'] ?? ''}||${row?.itemNo ?? ''}`
  return scheduledKeys.value.has(key)
}
/** 品号列（BOM 行）：queryOrderBom 返回的 ddkpsj（可排数量）<= 0 表示已排完 → 单元格变浅蓝 */
const cellClassForBomDone = ({ row }) => {
  const raw = row?.ddkpsj
  if (raw === null || raw === undefined || raw === '') return ''
  const v = Number(raw)
  return !isNaN(v) && v <= 0 ? 'bom-done-cell' : ''
}

/** 左侧 BOM 表：表格级 cell-class-name
 *  - 第 1 列（品号/树形目录列）ddkpsj <= 0 → bom-done-cell 浅蓝 */
const leftCellClassName = ({ row, columnIndex }) => {
  if (columnIndex === 0 && cellClassForBomDone({ row })) return 'bom-done-cell'
  return ''
}

/** 中间 BOM 表当前选中行的品号（用于右表同行品号高亮） */
const currentBomItemNo = ref('')
const bomRowItemNo = (row) => row?.itemNo || (row?.level === 1 ? row?.bmba001 : row?.bmba003) || ''
const onBomCurrentChange = (currentRow) => {
  currentBomItemNo.value = currentRow ? bomRowItemNo(currentRow) : ''
}

/** 保存失败的行：黄色背景 + 定位（优先级高于其它高亮） */
const errorRowObjs = ref(new Set())
const clearErrorRows = () => { errorRowObjs.value = new Set() }
const clearRowError = (row) => {
  if (!errorRowObjs.value.has(row)) return
  const next = new Set(errorRowObjs.value)
  next.delete(row)
  errorRowObjs.value = next
}
const markErrorRow = (row) => {
  if (!row) return
  errorRowObjs.value = new Set([row])
  rightTableRef.value?.setCurrentRow?.(row)
}

/** 右侧明细表：品号与中间表当前选中行品号相同的行 → 浅蓝背景；
 *  可排数量为 0 → 字体变淡；未排完（>0）→ 字体加深；
 *  被人工改动过的行 / 保存失败的行 → 黄色背景。
 *  （用户 2026-11-20 口径：一眼看出改了哪些行。注意：新插入行(无 _origin)是批量展开/新增加入的，
 *    并非「改动」，不标黄——否则批量展开后整屏全黄，反而失去标识意义。保存失败行仍由上方 errorRowObjs 标黄） */
const rightRowClassName = ({ row }) => {
  if (errorRowObjs.value.has(row)) return 'save-error-row'
  // 仅「从库加载后有 _origin 快照且字段被改动」的行标黄；新插入行无 _origin，不标黄
  if (row?._origin && isRowDirty(row)) return 'save-error-row'
  const cls = []
  if (currentBomItemNo.value && row?.sfahuc002 === currentBomItemNo.value) cls.push('right-hit-row')
  const q = Number(row?.orderSchedulableQty)
  if (q === 0) cls.push('right-zero-row')
  else if (q > 0) cls.push('right-active-row')
  return cls.join(' ')
}

/** 递归收集所有树节点 */
const flattenTree = (nodes, out = []) => {
  for (const node of nodes || []) {
    out.push(node)
    if (node.children?.length) flattenTree(node.children, out)
  }
  return out
}

const toggleExpand = () => {
  expandAll.value = !expandAll.value
}

/** 中间表数据：树形模式用原始结构，平铺模式把子节点展开成扁平列表 */
const displayData = computed(() => {
  if (treeMode.value) return bomTree.value
  const out = []
  const walk = (list) => {
    list.forEach((n) => {
      const { children, ...rest } = n
      out.push(children && children.length ? rest : n)
      if (children && children.length) walk(children)
    })
  }
  walk(bomTree.value)
  return out
})

/**
 * BOM 行（第一列）自适应列宽：按当前数据里「最宽的行」计算宽度。
 * Element Plus 不会按内容自动伸缩列宽，所以这里用 canvas 测量每行文字像素宽度，
 * 树形模式下再累加「层级缩进 + 展开箭头」，取最大值作为列宽。
 */
let _measureCtx = null
const bomColWidth = computed(() => {
  const list = displayData.value || []
  if (!list.length) return 170
  if (!_measureCtx) {
    _measureCtx = document.createElement('canvas').getContext('2d')
    _measureCtx.font = '13px Arial'   // 与表格正文字号一致
  }
  const INDENT = 16   // el-table 默认每层缩进
  const CARET = 18    // 带子节点的行前的展开箭头宽度
  const PAD = 20      // 单元格内边距
  let max = 0
  // 树形模式下子节点嵌套在 children 里，必须递归遍历所有层级；平铺模式下 list 已是扁平，
  // 递归到 children 为空自然停止，两种模式统一用递归即可。
  const visit = (nodes) => {
    for (const r of (nodes || [])) {
      const no = (r.level === 1 ? r.bmba001 : r.bmba003) || '-'
      let text = no
      if (r.bmba009) text += '/' + r.bmba009
      if (r.bmba010) text += '/' + r.bmba010
      let w = _measureCtx.measureText(text).width
      if (treeMode.value) {
        w += (Math.max(r.level || 1, 1) - 1) * INDENT
        if (r.children && r.children.length) w += CARET
      }
      if (w > max) max = w
      if (r.children && r.children.length) visit(r.children)
    }
  }
  visit(list)
  // 在「最大内容宽度」上 +10 文字余量，再加 PAD 单元格内边距，末位再 +10 应对数据多一位；
  // 下限 100（保证表头两个图标按钮能放下）；取消上限，超长品号也能完整显示
  return Math.max(Math.ceil(max) + 10 + PAD + 10, 100)
})

/** 在“树形目录”与“平铺”之间切换 */
const toggleTreeMode = () => {
  treeMode.value = !treeMode.value
}

/** 右侧明细表当前勾选的行（仅在 < 撤销时使用） */
const rightSelectedRows = ref([])
/** 点 < 移除的行，暂存待保存时调 /deleteSfahuc 从数据库删除 */
const pendingDeleteList = ref([])

/** 左侧勾选用：以 row.id 独立记录，不随树形级联 */
const leftCheckedIds = ref(new Set())
/** 把整棵树（含子节点）拍平成数组 */
const flattenBom = (rows, acc = []) => {
  if (!Array.isArray(rows)) return acc
  for (const r of rows) {
    acc.push(r)
    if (Array.isArray(r.children) && r.children.length) flattenBom(r.children, acc)
  }
  return acc
}
/** 当前勾选的行对象（供 > 按钮使用） */
const leftSelectedRows = computed(() =>
  flattenBom(bomTree.value).filter((r) => leftCheckedIds.value.has(r.id))
)
/** 行号：按树的展开顺序从 1 依次递增，id -> 行号 */
const bomRowNoMap = computed(() => {
  const map = new Map()
  flattenBom(bomTree.value).forEach((r, i) => map.set(r.id, i + 1))
  return map
})
const rowNoOf = (row) => bomRowNoMap.value.get(row?.id) ?? ''
/** 左侧表头全选：选中/取消所有行（不含级联逻辑） */
const allLeftChecked = computed(() => {
  const all = flattenBom(bomTree.value)
  return all.length > 0 && all.every((r) => leftCheckedIds.value.has(r.id))
})
const someLeftChecked = computed(() => leftCheckedIds.value.size > 0)

const syncLeftChecked = (nextSet) => {
  leftCheckedIds.value = nextSet
}
const onToggleLeftRow = (row, val) => {
  const s = new Set(leftCheckedIds.value)
  if (val) s.add(row.id)
  else s.delete(row.id)
  syncLeftChecked(s)
}
const onToggleAllLeft = (val) => {
  const s = new Set()
  if (val) for (const r of flattenBom(bomTree.value)) s.add(r.id)
  syncLeftChecked(s)
}
const onRightSelectionChange = (rows) => {
  rightSelectedRows.value = rows
}

/** 右表当前点击行（highlight-current-row） */
const currentRightRow = ref(null)
const onRightCurrentChange = (row) => {
  currentRightRow.value = row
}

/** 最左侧未出货订单表行级 class：wpsl（未排数量）<= 0 → 浅蓝背景 */
const unfinishedRowClassName = ({ row }) => {
  const v = Number(row?.wpsl)
  if (row?.wpsl !== '' && row?.wpsl != null && !Number.isNaN(v) && v <= 0) return 'wpsl-zero-row'
  return ''
}

/** 中间 BOM 表行级 class：订单号+订单序号+品号 与右表选中行（点击或勾选）相同的行 → 浅蓝背景 */
const bomRowClassName = ({ row }) => {
  const keys = new Set()
  if (currentRightRow.value) {
    keys.add(`${currentRightRow.value.sfahuc004 ?? ''}||${currentRightRow.value.sfahuc005 ?? ''}||${currentRightRow.value.sfahuc002 ?? ''}`)
  }
  for (const r of rightSelectedRows.value) {
    keys.add(`${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`)
  }
  if (keys.size && keys.has(`${row['订单号'] ?? ''}||${row['订单序号'] ?? ''}||${bomRowItemNo(row) ?? ''}`)) return 'bom-hit-row'
  return ''
}

/**
 * 左侧勾选的行 → 加入右侧明细表。
 * 按品号(sfaa010) 调 /querySchedulableWorkOrders 取可排工单，
 * 用返回中的 工单号(sfaadocno) / 预计开工(sfaa019) / 预计完工(sfaa020) /
 * 成本中心(sfaa068) / 可排数量(kpsl) 填入对应字段（取不到则留空）。
 * 再自动计算 sfahucseq = 现有最大序号 + 1，并把品号写入命中集合使左侧变蓝。
 */
/** 把某条可排程工单信息回填到右表行：
 *  工单号 sfahuc001←sfaadocno，开工 sfahuc006←sfaa019，完工 sfahuc007←sfaa020，
 *  成本中心 sfahuc008←sfaa068，工单数量 sfahuc009/sfahuc003←kpsl(可排数量) */
const applyWorkOrderInfo = (row, info) => {
  if (!row || !info) return
  row.sfahuc001 = info.sfaadocno ?? ''
  row.sfahuc006 = toDateStr(info.sfaa019)
  row.sfahuc007 = toDateStr(info.sfaa020)
  row.sfahuc008 = info.sfaa068 ?? ''
  if (info.ooefl003) row.costCenterName = info.ooefl003
  const qty = info.kpsl ?? info.sfaa012 ?? '' // 工单可排数量（kpsl 优先）
  row.sfahuc009 = qty   // 工单数量（显示列）
  row.sfahuc003 = qty   // 工单数量（保存字段）
  // 用户 2026-11-20 口径：下拉框改选工单后，排程数量 = min(工单可排数量, 可排数量)。
  //   工单可排数量 > 可排数量 → 排程数量 = 可排数量；
  //   工单可排数量 < 可排数量 → 排程数量 = 工单可排数量。
  // 坑点：orderSchedulableQty 在库加载行(loadScheduled)与新插入行(onMoveToRight)都有值；
  //   但缺失时不能当 0，否则会把排程数量清成 0，故缺失时退回工单可排数量。
  //   工单可排数量本身非法/缺失也保持原值，避免写入 NaN。
  const orderAvail = toNumOrNull(row.orderSchedulableQty)
  const workAvail = toNumOrNull(qty)
  if (orderAvail !== null && workAvail !== null) {
    row.sfahuc016 = workAvail >= orderAvail ? orderAvail : workAvail
  } else {
    row.sfahuc016 = workAvail !== null ? workAvail : (qty ?? '')
  }
}

/** 默认工单号：下拉选项中 可排数量(kpsl) == 订单需求量(sfahuc011) 的那条 */
const applyWorkOrderDefault = (row) => {
  const list = row._woOptions || []
  if (!list.length) return
  // 已由 > 插入时带入工单号的行不覆盖，保留多条返回的逐行结果
  if (row.sfahuc001) return
  const need = Number(row.sfahuc011)
  const hit = isNaN(need)
    ? null
    : list.find((o) => Number(o.kpsl ?? o.sfaa012) === need)
  if (hit) applyWorkOrderInfo(row, hit)
}

/** 品号 -> 品名 缓存（/searchItemDesc 查询结果，同品号只查一次） */
const itemNameCache = ref({})
/** 为右表某行补品名：优先用缓存，否则按品号(sfahuc002)调 /searchItemDesc */
const ensureItemName = async (row) => {
  if (!row) return
  const itemNo = String(row.sfahuc002 ?? '').trim()
  if (!itemNo) return
  if (row.itemName) return
  if (itemNameCache.value[itemNo]) {
    row.itemName = itemNameCache.value[itemNo]
    return
  }
  try {
    const res = await searchItemDesc({ imaal001: itemNo })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    const name = Array.isArray(list) && list.length ? (list[0]?.imaal003 ?? '') : ''
    itemNameCache.value = { ...itemNameCache.value, [itemNo]: name }
    row.itemName = name
  } catch (e) {
    // 查询失败留空，不影响主流程
  }
}

/** 单头文本框：展示各接口提交的 JSON（仅请求，不含返回） */
const woBindJson = ref('')
const reqJsonMap = ref({})
const setReqJson = (apiName, body) => {
  reqJsonMap.value = { ...reqJsonMap.value, [apiName]: body }
  woBindJson.value = JSON.stringify(reqJsonMap.value, null, 2)
}

/** 数值展示：空值原样返回，数字去掉多余小数 */
const fmtNum = (v) => {
  if (v === '' || v === null || v === undefined) return ''
  const n = Number(v)
  return isNaN(n) ? String(v) : Number(n.toFixed(6)).toString()
}
/** 转数字，无法转换时返回 null */
const toNumOrNull = (v) => {
  if (v === '' || v === null || v === undefined) return null
  const n = Number(v)
  return isNaN(n) ? null : n
}

/** 可排数量 = 订单需求量 - 已排数量；结果为负时按 0 显示 */
const calcOrderSchedulableQty = (needQty, doneQty) => {
  if (needQty === null) return ''
  const v = needQty - (doneQty ?? 0)
  return v < 0 ? 0 : v
}

/** 为右表某行加载工单下拉选项：
 *  调 /querySchedulableWorkOrders，sfaa010 = 该行品号(sfahuc002)，sfaastus 默认 M,F,N,C */
const ensureWorkOrderOptions = async (row) => {
  if (!row) return
  if (row._woLocked) return // 保留兼容：若为只读行则不加载下拉（当前工单号一律可编辑，此分支不会命中）
  if (Array.isArray(row._woOptions) && row._woOptions.length) return
  if (row._woLoading) return
  const itemNo = row.sfahuc002 ?? ''
  if (!itemNo) { row._woOptions = []; return }
  const reqBody = {
    token: TOKEN,
    sfaaent: form.enterpriseCode || '60',
    sfaasite: form.site || 'NBYL',
    sfaa010: itemNo,
    // 订单号/订单序号（来源单号/来源序号）一并下发，后端据此匹配并返回默认行
    sfaa022: row.sfahuc004 ?? '',
    sfaa023: row.sfahuc005 ?? '',
    // 用户 2026-11-20 口径：工单下拉框保留 sfaastus in ('F','N','Y')：
    //   F=发放中、N 与 Y 用户明确要求保留（不要去掉）；其它状态(M/C 等)不显示（关联查询仍用 'M,F,N,C'，不受此影响）。
    //   「已入完库」的工单不在这里过滤，而是由下方按 sfaa012-sfaa050=0 前端过滤。
    //   注意：库存行(sfaadocno='库存')由后端从计划档独立构造，不受 sfaastus 过滤，仍会返回。
    sfaastus: 'F,N,Y'
  }
  row._woLoading = true
  setReqJson('querySchedulableWorkOrders', reqBody)
  try {
    const res = await fetchSchedulableWorkOrders(reqBody)
    const master = res.data?.master ?? res.data?.data ?? []
    // 用户 2026-11-20 口径：下拉框再去掉「已入完库」的工单（未入库 = sfaa012 - sfaa050 = 0）。
    //   库存行不是真实工单、无入库概念，必须保留，否则库存默认供应无法在下拉里出现。
    row._woOptions = (Array.isArray(master) ? master : []).filter((o) => {
      if (String(o.sfaadocno ?? '').trim() === '库存') return true
      const unrecv = (toNumOrNull(o.sfaa012) ?? 0) - (toNumOrNull(o.sfaa050) ?? 0)
      return unrecv !== 0
    })
  } catch (e) {
    row._woOptions = []
  } finally {
    row._woLoading = false
  }
  applyWorkOrderDefault(row)
}

/** 手动选择工单号后：把对应日期/成本中心/工单数量填入 */
const onWorkOrderChange = (row) => {
  const info = (row._woOptions || []).find((o) => o.sfaadocno === row.sfahuc001)
  if (info) applyWorkOrderInfo(row, info)
}

/**
 * 计算需求日期（sfahuc022）+ 上级工单号（sfahuc025）。
 * 需求日期口径不变：从直接上阶向上找首个有开工日期的祖先，整条链都没有才用出货日期(xmdd011)兜底。
 * 2026-12-04 上级工单号口径调整（用户确认）：取「直接父级」在右表已排定行的工单号串，
 *   同一父级多张工单用空格分隔全部保留；不取「提供需求日期的祖先」，也不再截 20 字符。
 *   坑点：批量展开时 BOM 节点 sfaadocno 会混入同品号其它订单的工单，必须按右表父级行取，避免串单；
 *   若父级尚未进入右表（手工单独加行）才回退到 BOM 节点 sfaadocno。根节点返回空串。
 * 坑点：SFAHUC025 原 VARCHAR2(20) 需 DBA 扩容到 200，否则多工单串保存会 ORA-12899。
 */
const resolveDemandInfo = (row) => {
  if (!row) return { date: '', parentWo: '', parentItem: '' }
  // 在树中定位该行，记录祖先链（chain[0]=根 … 最后一个=直接上阶）
  let ancestors = []
  const findPath = (list, chain) => {
    for (const n of list || []) {
      if (n.id === row.id) { ancestors = chain; return true }
      if (Array.isArray(n.children) && n.children.length && findPath(n.children, [...chain, n])) return true
    }
    return false
  }
  findPath(bomTree.value, [])
  // 需求日期仍按原口径逐级向上找开工日期，与上级工单号来源解耦
  let date = ''
  for (let i = ancestors.length - 1; i >= 0; i--) {
    const d = toDateStr(ancestors[i]?.sfaa019)
    if (d) { date = d; break }
  }
  if (!date) date = toDateStr(row.xmdd011)
  // 上级工单号：按同订单+序号+品号+层级定位右表中的直接父级行，收集其工单号（多张空格分隔）
  const parent = ancestors[ancestors.length - 1]
  let parentWo = ''
  let parentItem = ''
  if (parent) {
    const pNo = String(parent['订单号'] ?? '').trim()
    const pSeq = String(parent['订单序号'] ?? '').trim()
    const pItem = String((parent.itemNo || (Number(parent.level) === 1 ? parent.bmba001 : parent.bmba003)) ?? '').trim()
    parentItem = pItem   // 上阶品号：直接上阶 BOM 节点的品号，与上级工单号一起写入 sfahuc029
    const pLevel = String(parent.level ?? '').trim()
    const wos = new Set()
    for (const r of scheduledList.value || []) {
      if (String(r.sfahuc004 ?? '').trim() !== pNo) continue
      if (String(r.sfahuc005 ?? '').trim() !== pSeq) continue
      if (String(r.sfahuc002 ?? '').trim() !== pItem) continue
      if (String(r.sfahuc026 ?? '').trim() !== pLevel) continue
      const w = String(r.sfahuc001 ?? '').trim()
      if (w) wos.add(w)
    }
    parentWo = wos.size ? [...wos].sort().join(' ').slice(0, 200)
      : String(parent.sfaadocno ?? '').trim().replace(/\s+/g, ' ').slice(0, 200)
  }
  return { date, parentWo, parentItem }
}

/** 兼容原有调用：只取需求日期 */
const resolveDemandDate = (row) => resolveDemandInfo(row).date

/**
 * 自动匹配工单筛选（用户 2026-11-27 口径：③ 是兜底条件，前面 A→B→C 都用③；
 *   只有前面条件都找不到/没排满时，才由 buildAutoMatchInfos 传 ignoreFinishDate:true 去掉③再找一轮）。
 *   A：① 可排数量(kpsl)>=剩余M' ② 无来源单号(sfaa022空) ③ 预计完工(sfaa020)<=需求日期
 *      ④ sfaastus='F'(发放中) ⑤ 未入库(sfaa012-sfaa050)>0 ⑥ 未入库>=M' → 取完工最早
 *   B：在 A 条件上去掉 ②（无来源单号），其余不变。
 *   C：在 B 条件上去掉 ①（kpsl>=M'）——单个工单不够排时；每填一行后剩余 M' 递减，
 *      继续找满足 ③④⑤⑥ 的下一个工单（⑦完工最早，由早到晚依次取，累加到=M'）。
 *      用 excludeDocnos 排除已选工单，避免重复选同一工单造成死循环/重复行。
 *  兜底轮：ignoreFinishDate=true 跳过③；ignoreSource=true 时连②也跳过（A 也不要求来源单号为空）；
 *    ignoreUnrecvGte=true 时再跳过⑥（单张未入库>=剩余）——2026-11-27 最后一层，
 *    让「多张小工单按可排数量逐张累加」真正能启动，否则 C 层会被⑥卡死一张都选不到。
 * @param opts.requireKpslGte 是否要求①：A/B=true，C=false
 * @param opts.requireNoSource 是否要求②：A=true，B/C=false
 * @param opts.excludeDocnos 已占用工单号集合（C 循环用，避免重复选同一工单）
 * @param opts.ignoreFinishDate 兜底为 true 时跳过③（完工<=需求日期）
 * @param opts.ignoreSource 兜底为 true 时跳过②（来源单号为空）
 * @param opts.ignoreUnrecvGte 兜底为 true 时跳过⑥（未入库>=剩余），仍保留⑤未入库>0
 * 返回命中的工单候选对象；都不满足返回 null。
 */
const pickAutoWorkOrder = (woRows, remainQty, demandDate, opts = {}) => {
  const M = remainQty
  const requireKpsl = opts.requireKpslGte !== false
  // 2026-12-03 原配工单：来源单号/序号与当前订单一致时最高优先，且不被 A 层「无来源」条件排除
  const sourceOrderNo = String(opts.sourceOrderNo ?? '').trim()
  const sourceOrderSeq = String(opts.sourceOrderSeq ?? '').trim()
  const requireNoSource = !!opts.requireNoSource && !opts.ignoreSource  // 2026-11-27 兜底可跳过②
  const isSourceMatch = (o) => sourceOrderNo !== ''
    && String(o.sfaa022 ?? '').trim() === sourceOrderNo
    && String(o.sfaa023 ?? '').trim() === sourceOrderSeq
  const exclude = opts.excludeDocnos || null
  const ignoreFinishDate = !!opts.ignoreFinishDate
  const ignoreUnrecvGte = !!opts.ignoreUnrecvGte // 2026-11-27 最后一层：允许小工单逐张累加
  const ok = (o) => {
    if (exclude && exclude.has(String(o.sfaadocno ?? '').trim())) return false
    if (requireKpsl && (toNumOrNull(o.kpsl) ?? 0) < M) return false                 // ① 可排数量 >= 剩余
    if (requireNoSource && String(o.sfaa022 ?? '').trim() && !isSourceMatch(o)) return false // ② 无来源单号（原配除外）
    const stus = String(o.sfaastus ?? '').trim().toUpperCase()
    if (stus !== 'F') return false                                                 // ④ 发放中
    const unrecv = (toNumOrNull(o.sfaa012) ?? 0) - (toNumOrNull(o.sfaa050) ?? 0)
    if (!(unrecv > 0)) return false                                                // ⑤ 未入库 > 0
    // ⑥ 未入库 >= 剩余：仅最后一层兜底(ignoreUnrecvGte)跳过，让 C 层能选第一张小工单
    if (!ignoreUnrecvGte && unrecv < M) return false
    // ③ 完工<=需求日期：仅兜底轮(ignoreFinishDate)跳过
    if (!ignoreFinishDate) {
      const finish = toDateStr(o.sfaa020)
      if (!finish || !demandDate || String(finish) > String(demandDate)) return false
    }
    return true
  }
  const pool = (woRows || []).filter(ok)
  // 排序：原配工单优先，其次才是完工日期最早（ISO 日期字符串可直接比较）
  return pool.slice().sort((x, y) => {
    const sx = isSourceMatch(x) ? 0 : 1
    const sy = isSourceMatch(y) ? 0 : 1
    if (sx !== sy) return sx - sy
    return String(toDateStr(x.sfaa020)).localeCompare(String(toDateStr(y.sfaa020)))
  })[0] || null
}

/**
 * 右表不能自动匹配到工单时的适配（用户 2026-11-20 口径 + C 补充 + 2026-11-27 三层兜底）：
 *  候选来自 /querySchedulableWorkOrders（含 sfaadocno='库存' 的库存行 + 可排工单）。
 *  1) 库存可供给之和 >= 可排数量 M → 一行库存，排程数量=M
 *  2) 0 < 库存之和 < M → 一行库存(排程数量=库存之和) + 剩余 M'=M-库存之和 按 A→B→C 顺序匹配工单：
 *     A(①+②+③④⑤⑥) → B(①+③④⑤⑥) → C(③④⑤⑥，去掉①，按完工由早到晚循环拼接工单)
 *  3) 无库存：同样先按 A→B→C 匹配工单（原来直接返回空行）。
 *  2026-11-27 逐层兜底（只有上一层没排满才进下一层，usedDocnos 全程共享防重复/死循环）：
 *    第2层：去掉③（完工<=需求日期）——原来已有；
 *    第3层：连②（A 要求 sfaa022 来源单号为空）也去掉——本轮 ignoreSource=true；
 *    第4层：库存也去掉「来源单号为空/等于当前订单」限制——把 extraStockRows
 *           （后端 includeNoSourceStock=Y 返回、sfaa022 留空的库存行）补进来；仍有剩余再按最宽松条件补工单。
 *    第5层（2026-11-27 最后一层）：再去掉⑥「单张未入库 >= 剩余」，只要求状态 F、未入库>0、可排数量>0，
 *           按完工日期由早到晚逐张累加，直到排满或候选耗尽——解决多张小工单一张都选不到的问题。
 *  命中库存或工单的行打 _autoMatch，保存写 sfahuc023='Y'；空明细行不打标（等用户手动绑定）。
 * @param extraStockRows 第4层专用的「不限来源单号」库存候选（来自独立一次 schema 查询）
 * @param usedDocnos 已占用的工单号（2026-11-27：已关联工单先入右表，补缺时必须排除，避免重复选同一张）
 */
const buildAutoMatchInfos = (candidates, demandDate, remainQty, extraStockRows = [], usedDocnosArg = [], sourceOrderNo = '', sourceOrderSeq = '') => {
  const M = toNumOrNull(remainQty) ?? 0
  if (M <= 0) return []
  const list = Array.isArray(candidates) ? candidates : []
  // 2026-12-03 库存行优先：来源单号=订单号 && 来源序号=序号(row_flag=1) 的库存排最前，
  // 其次其它来源库存，最后无来源库存；逐行按 kpsl 消耗，不同来源不合并成一笔。
  const stockScore = (o) => {
    const flag = Number(toNumOrNull(o.row_flag) ?? 0)
    const srcMatch = flag === 1 && !!sourceOrderNo
      && String(o.sfaa022 ?? '').trim() === sourceOrderNo
      && String(o.sfaa023 ?? '').trim() === sourceOrderSeq
    return srcMatch ? 0 : (flag === 1 ? 1 : 2)
  }
  const stockRows = list.filter((o) => String(o.sfaadocno ?? '').trim() === '库存')
    .sort((a, b) => {
      const sa = stockScore(a); const sb = stockScore(b)
      if (sa !== sb) return sa - sb
      return (toNumOrNull(b.kpsl) ?? 0) - (toNumOrNull(a.kpsl) ?? 0)
    })
  const woRows = list.filter((o) => String(o.sfaadocno ?? '').trim() !== '库存')
  const force = (info, qty) => ({ ...info, _forceQty: qty, _autoMatch: true })
  const infos = []
  let left = M
  for (const o of stockRows) {
    if (left <= 0) break
    const avail = Math.max(0, toNumOrNull(o.kpsl) ?? 0)
    if (avail <= 0) continue
    const fill = Math.min(avail, left)
    infos.push(force({ ...o, sfaadocno: '库存' }, fill))
    left -= fill
  }
  if (left <= 0) return infos
  // 工单适配：usedDocnos 跨所有兜底层共享，并带入已关联工单号，防重复选/死循环
  const usedDocnos = new Set(
    (Array.isArray(usedDocnosArg) ? usedDocnosArg : [])
      .map((d) => String(d ?? '').trim())
      .filter(Boolean)
  )
  /**
   * @param ignoreFinishDate true=跳过③（完工<=需求日期）
   * @param ignoreSource     true=跳过②（A 也不要求来源单号为空）——第3层及以后使用
   * @param ignoreUnrecvGte  true=跳过⑥（未入库>=剩余）——第5层使用，允许多张小工单累加
   */
  const fillWithWorkOrders = (ignoreFinishDate, ignoreSource, ignoreUnrecvGte = false) => {
    let guard = 0
    while (left > 0 && guard++ < 10000) {
      // A→B→C：先试单工单满足(A/B)，再退到循环多工单(C)
      // 注意 B/C 本来就不要求②，所以 ignoreSource 只影响第一个 A 分支
      let wo = pickAutoWorkOrder(woRows, left, demandDate,
        { requireKpslGte: true, requireNoSource: true, excludeDocnos: usedDocnos, ignoreFinishDate, ignoreSource, ignoreUnrecvGte, sourceOrderNo, sourceOrderSeq })
      if (!wo) wo = pickAutoWorkOrder(woRows, left, demandDate,
        { requireKpslGte: true, excludeDocnos: usedDocnos, ignoreFinishDate, ignoreSource, ignoreUnrecvGte, sourceOrderNo, sourceOrderSeq })
      if (!wo) wo = pickAutoWorkOrder(woRows, left, demandDate,
        { requireKpslGte: false, excludeDocnos: usedDocnos, ignoreFinishDate, ignoreSource, ignoreUnrecvGte, sourceOrderNo, sourceOrderSeq })
      if (!wo) break
      const docno = String(wo.sfaadocno ?? '').trim()
      usedDocnos.add(docno)
      const avail = toNumOrNull(wo.kpsl ?? wo.sfaa012) ?? 0
      if (!(avail > 0)) break
      const fill = avail >= left ? left : avail
      infos.push(force(wo, fill))
      left -= fill
    }
  }
  // 第1层：带③（完工<=需求日期），A 要求来源单号为空
  fillWithWorkOrders(false, false)
  // 第2层：前面没排满 → 去掉③再找一轮（完工早晚只用于由早到晚排序）
  if (left > 0) fillWithWorkOrders(true, false)
  // 第3层：还没排满 → 连②也去掉（A 也允许带来源单号的工单）
  if (left > 0) fillWithWorkOrders(true, true)
  // 第4层：还没排满 → 库存也去掉「来源单号为空/等于当前订单」限制。
  //   extraStockRows 的 sfaa022 已被后端置空，代表不限来源的库存供应；按 品号+可供给数量 去重，
  //   避免和上面按订单取到的库存行重复占用同一笔库存。
  if (left > 0 && Array.isArray(extraStockRows) && extraStockRows.length) {
    const stockKey = (o) => `${String(o.sfaa010 ?? '').trim()}||${toNumOrNull(o.kpsl) ?? 0}`
    const usedStockKeys = new Set(stockRows.map(stockKey))
    const noSourceStocks = extraStockRows
      .filter((o) => String(o.sfaadocno ?? '').trim() === '库存')
      .filter((o) => !usedStockKeys.has(stockKey(o)) && (toNumOrNull(o.kpsl) ?? 0) > 0)
    const extraQty = noSourceStocks.reduce((s, o) => s + (toNumOrNull(o.kpsl) ?? 0), 0)
    if (extraQty > 0) {
      const fill = extraQty >= left ? left : extraQty
      const first = noSourceStocks[0] || {}
      infos.push(force({ ...first, sfaadocno: '库存', kpsl: fill }, fill))
      left -= fill
    }
    // 库存补进来后还有剩余：先按去③去②条件补一轮工单
    if (left > 0) fillWithWorkOrders(true, true)
  }
  // 第5层：以上都还有剩余 → 连⑥也去掉，允许按 kpsl 逐张累加小工单（仍要求 F、未入库>0）
  if (left > 0) fillWithWorkOrders(true, true, true)
  // 仍有剩余：留一行空明细等用户填写，不打 _autoMatch
  if (left > 0) infos.push({})
  return infos
}

const onMoveToRight = async (opts = {}) => {
  const inputRows = opts.rows ?? leftSelectedRows.value
  const report = opts.onProgress ?? (() => {})
  // 2026-11-27 批量展开：主表层级1行的开工/完工日期映射（键=订单号||品号），生成层级1新行时直接带入
  const topDates = opts.topDates || null
  // 2026-12-03 右表预计开工日期：层级1取主表开工日，其余取 BOM 行带出的工单开工日
  const planStartOfRow = (row, orderNo, itemNo, demandDate = '') => {
    const td = topDates?.get?.(`${orderNo || ''}||${itemNo || ''}`)
    const top = Array.isArray(td) ? td[0] : (td && typeof td === 'object' ? td.start : '')
    const woDate = String(top ?? '').trim() || String(row?.sfaa019 ?? '').trim()
    // 下阶 BOM 节点通常没有 sfaa019，topDates 也只按层级1品号缓存；
    // 此时用「需求日期=直接上阶开工」作为右表预计开工日期兜底（与 sfahuc022 同口径）。
    return (woDate || String(demandDate ?? '').trim()).slice(0, 10)
  }
  // 2026-12-03 库存匹配前先按「自动调整适配生产日期」同款规则预推算右表最终预计开工日：
  // A10/A26 下阶 = 层级1开工 - 15 天；A30→A30 与上级对齐；其余回退到 planStartOfRow。
  const expectedStartOfRow = (row, demandDate = '') => {
    const itemNo = row.itemNo || (Number(row.level) === 1 ? row.bmba001 : row.bmba003) || ''
    const fallback = planStartOfRow(row, row['订单号'], itemNo, demandDate)
    const orderNo = String(row['订单号'] ?? '').trim()
    const orderSeq = String(row['订单序号'] ?? '').trim()
    const topRow = rows.find(r => String(r['订单号'] ?? '').trim() === orderNo
      && String(r['订单序号'] ?? '').trim() === orderSeq
      && Number(String(r.level ?? '').trim()) === 1)
    if (!topRow) return fallback
    const topItem = topRow.itemNo || topRow.bmba001 || topRow.bmba003 || ''
    const td = topDates?.get?.(`${orderNo}||${topItem}`)
    const topStart = String(td?.start ?? toDateStr(topRow.sfaa019) ?? '').trim().slice(0, 10)
    if (!topStart) return fallback
    const topCc = String(topRow.sfaa068 ?? '').trim().toUpperCase()
    const cc = String(row.sfaa068 ?? '').trim().toUpperCase()
    if (cc === 'A10' || cc === 'A26') {
      const d = parseYMDDate(topStart)
      if (d) { d.setDate(d.getDate() - 15); return formatYMDDate(d) }
    }
    if (topCc === 'A30' && cc === 'A30') return topStart
    return fallback
  }
  if (!inputRows.length) {
    if (!opts.silent) ElMessage.warning('请先在左侧 BOM 表勾选要加入排程的行')
    return 0
  }
  report(5, '准备加入排程明细')
  // 计算当前最大序号
  const seqs = (scheduledList.value || [])
    .map(r => parseInt(r.sfahucseq, 10))
    .filter(n => !isNaN(n))
  let nextSeq = seqs.length ? Math.max(...seqs) + 1 : 1

  const newKeys = new Set(scheduledKeys.value)
  // 2026-11-27 展开加入右表不允许重复：判重口径与保存主键一致 =
  //   账套+据点+工单号(sfahuc001)+品号(sfahuc002)；账套/据点当前页固定，故前端按「工单号||品号」判重。
  //   工单号为空的手工占位行不参与判重（用户还要在空行上手动选工单），品号为空也不判重。
  const woItemKey = (wo, item, orderNo = '', orderSeq = '') => {
    const w = String(wo ?? '').trim()
    const i = String(item ?? '').trim()
    if (!w || !i) return ''
    // 2026-12-03 可供应库存/占位行同品号会被多张订单使用，必须带订单号+序号判重
    if (w === '可供应库存' || w === '无法配到工单') return `${w}||${i}||${orderNo}||${orderSeq}`
    return `${w}||${i}`
  }
  // 2026-12-04：改为 Map 保留行对象，重复行命中时可直接回填 sfahuc025（直接父级工单号）
  const existingWoItemRows = new Map()
  for (const r of scheduledList.value || []) {
    const k = woItemKey(r.sfahuc001, r.sfahuc002, r.sfahuc004, r.sfahuc005)
    if (k) existingWoItemRows.set(k, r)
  }
  const skippedDup = []
  const allRows = inputRows
  // 可排数量为 0 的行不加入右表：
  // ① 中间表 BOM 行的 ddkpsj <= 0（后端按 订单需求用量 - 已排工单量 计算）
  // ② 右表已加载行中 orderSchedulableQty = 0 的 订单号+序号+品号（避免重复加入）
  const rows = []
  const skippedDone = []
  const zeroRightKeys = new Set()
  for (const r of scheduledList.value) {
    if (r.orderSchedulableQty === '' || r.orderSchedulableQty === null || r.orderSchedulableQty === undefined) continue
    if (Number(r.orderSchedulableQty) === 0) {
      zeroRightKeys.add(`${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`)
    }
  }
  for (const row of allRows) {
    const raw = row.ddkpsj
    const v = (raw === null || raw === undefined || raw === '') ? NaN : Number(raw)
    if (!isNaN(v) && v <= 0) { skippedDone.push(row); continue }
    const oNo = row['订单号'] ?? row.xmdddocno ?? ''
    const oSeq = row['订单序号'] ?? row.xmddseq ?? ''
    const item = row.itemNo || (row.level === 1 ? row.bmba001 : row.bmba003) || ''
    if (zeroRightKeys.has(`${oNo}||${oSeq}||${item}`)) { skippedDone.push(row); continue }
    rows.push(row)
  }
  if (!rows.length) {
    if (!opts.silent) ElMessage.warning('所选行可排数量均为 0（已排完），未加入排程')
    return 0
  }
  if (skippedDone.length && !opts.silent) {
    ElMessage.info(`已跳过 ${skippedDone.length} 行（可排数量为 0，已排完）`)
  }

  // 并发查可排工单（一批 4 条）：每个条件组合同时查三个接口
  //   ① queryWorkOrderBySource：按 品号+来源单号+来源序号 查已关联的工单（优先用）
  //   ② fetchSchedulableWorkOrders：按 品号 查「库存行 + 可排工单候选」，供①查不到时自动匹配（用户 2026-11-20 口径）
  //   ③ fetchSchedulableWorkOrders(includeNoSourceStock=Y)：按品号查不限来源单号的库存行，仅第4层兜底用
  // 关联条件：品号 sfaa010 + 订单号 sfaa022 + 订单序号 sfaa023 + 状态码 sfaastus，按条件组合去重
  const orderInfoMap = new Map()       // 条件组合 key -> 已关联工单 master[]（queryWorkOrderBySource）
  const schedCandidatesMap = new Map() // 条件组合 key -> 库存+可排工单候选 master[]（fetchSchedulableWorkOrders）
  const noSourceStockMap = new Map()   // 品号 -> 不限来源单号的库存行[]（最后一层兜底，按品号去重查）
  const CONCURRENCY = 4
  const condList = []
  const condKeySet = new Set()
  for (const row of rows) {
    const itemNo = row.itemNo || (row.level === 1 ? row.bmba001 : row.bmba003) || ''
    const cond = {
      sfaaent: form.enterpriseCode || '60',
      sfaasite: form.site || 'NBYL',
      sfaa010: itemNo,
      sfaastus: 'M,F,N,C',
      sfaa022: row['订单号'] ?? '',   // 来源单号（订单号）：关联按订单精确过滤
      sfaa023: row['订单序号'] ?? ''  // 来源序号（订单序号）
    }
    const key = `${cond.sfaa010}||${cond.sfaa022}||${cond.sfaa023}`
    if (condKeySet.has(key)) continue
    condKeySet.add(key)
    condList.push({ key, cond })
  }

  // 2026-12-03 原配工单优先：发现原配工单时先清掉同「订单号+序号+品号」的历史自动匹配/占位行，
  // 必须在查候选工单和已排量之前清理，否则旧自动行会把订单剩余量占满，只给原配工单剩 1。
  const cleanAutoRowsForSourceGroups = async (sourceGroups) => {
    // 2026-12-03 重排前清理所有来源组的历史自动匹配/占位行，不能只清「有原配工单」的组；
    // 否则无原配工单时旧「库存/无法配到工单」会占满订单剩余量，可供应库存层被 need-done<=0 跳过。
    const cleanOrders = []
    const cleanSeen = new Set()
    for (const g of sourceGroups || []) {
      const o = {
        no: String(g.sfaa022 ?? '').trim(),
        seq: String(g.sfaa023 ?? '').trim(),
        item: String(g.sfaa010 ?? '').trim()
      }
      if (!o.no || !o.item) continue
      const k = `${o.no}||${o.seq}||${o.item}`
      if (cleanSeen.has(k)) continue
      cleanSeen.add(k)
      cleanOrders.push(o)
    }
    if (!cleanOrders.length) return
    const autoRes = await queryAutoScheduleRows({
      sfahucent: form.enterpriseCode || '60',
      sfahucsite: form.site || 'NBYL',
      orders: cleanOrders
    })
    const autoRows = autoRes.data?.list ?? []
    if (!autoRows.length) return
    const delRes = await batchDeleteSfahuc(autoRows)
    const failed = delRes.data?.failed ?? []
    if (delRes.data?.success === false || failed.length) {
      throw new Error('清理历史自动匹配/占位行失败：' + (failed[0]?.message || delRes.data?.message || '未知错误'))
    }
  }

  // ===== 2026-12-01 P0-2 优化：用批量接口替代逐 key 串行循环 =====
  // 原逻辑：每个 condList.key 发 3 次 HTTP，CONCURRENCY=4 并发
  // 新逻辑：一次 batchQueryWorkOrderBySource（关联工单）+ 一次 batchQuerySchedulableWorkOrders（候选工单+库存兜底）
  //   总共 2 次 HTTP，批量接口内部 SQL 按 IN 子句批量查
  report(5, `批量查询关联工单 & 候选工单 (${condList.length} 个条件 key)...`)
  const batchOk = condList.length > 0  // 有 key 才尝试批量
  const allItemNos = [...new Set(condList.map(({ cond }) => cond.sfaa010))].filter(Boolean)
  let batchSourceOk = false, batchSchedOk = false

  if (batchOk) {
    try {
      const batchKeys = condList.map(({ cond }) => ({
        sfaa010: cond.sfaa010, sfaa022: cond.sfaa022, sfaa023: cond.sfaa023
      }))
      const sourceRes = await batchQueryWorkOrderBySource({
        sfaaent: form.enterpriseCode || '60',
        sfaasite: form.site || 'NBYL',
        sfaastus: 'M,F,N,C',
        keys: batchKeys
      })

      // 回填关联工单：按 (sfaa010, sfaa022, sfaa023) 分组
      const sourceGroups = sourceRes.data?.data ?? []
      for (const g of sourceGroups) {
        const k = `${g.sfaa010 ?? ''}||${g.sfaa022 ?? ''}||${g.sfaa023 ?? ''}`
        orderInfoMap.set(k, Array.isArray(g.master) ? g.master : [])
      }
      batchSourceOk = true

      // 2026-12-03：先清理原配工单同组的历史自动匹配/占位行，再查候选与已排量
      await cleanAutoRowsForSourceGroups(sourceGroups)

      const schedRes = await batchQuerySchedulableWorkOrders({
        sfaaent: form.enterpriseCode || '60',
        sfaasite: form.site || 'NBYL',
        sfaastus: 'F,N',
        items: allItemNos,
        // 2026-12-03 补「来源单号/序号=当前订单」的计划档库存行，供第3步优先匹配
        stockKeys: condList.map(({ cond }) => ({
          itemNo: cond.sfaa010, orderNo: cond.sfaa022, seq: cond.sfaa023
        })).filter((k) => k.itemNo && k.orderNo)
      })
      // 回填候选工单（按品号分组）
      const schedGroups = schedRes.data?.data ?? []
      const masterByItem = new Map()
      for (const g of schedGroups) {
        masterByItem.set(g.sfaa010, Array.isArray(g.master) ? g.master : [])
      }
      // 候选工单是品号级共享的，同一品号所有来源都能看到同一批候选
      for (const { key, cond } of condList) {
        schedCandidatesMap.set(key, masterByItem.get(cond.sfaa010) || [])
      }
      // 第 4 层兜底库存：从候选工单里 filter 出 sfaadocno='库存' 的行，按品号缓存
      for (const itemNo of allItemNos) {
        const allMaster = masterByItem.get(itemNo) || []
        noSourceStockMap.set(itemNo, allMaster.filter((o) => String(o.sfaadocno ?? '').trim() === '库存' && String(o.row_flag ?? '') !== '1'))
      }
      batchSchedOk = true
    } catch (e) {
      console.warn('[onMoveToRight] 批量接口失败，降级串行:', e?.message)
    }
  }

  // 降级兜底：任一批量接口失败时，回退原逐 key 串行循环（CONCURRENCY=4）
  if (!(batchSourceOk && batchSchedOk)) {
    for (let i = 0; i < condList.length; i += CONCURRENCY) {
      const batch = condList.slice(i, i + CONCURRENCY)
      await Promise.all(batch.map(async ({ key, cond }) => {
        await Promise.all([
          (async () => {
            try {
              const res = await queryWorkOrderBySource(cond)
              const master = res.data?.master ?? res.data?.data ?? []
              orderInfoMap.set(key, Array.isArray(master) ? master : [])
            } catch (e) { orderInfoMap.set(key, []) }
          })(),
          (async () => {
            try {
              const res = await fetchSchedulableWorkOrders({ ...cond, sfaastus: 'F,N' })
              const master = res.data?.master ?? res.data?.data ?? []
              schedCandidatesMap.set(key, Array.isArray(master) ? master : [])
            } catch (e) { schedCandidatesMap.set(key, []) }
          })(),
          (async () => {
            if (noSourceStockMap.has(cond.sfaa010)) return
            noSourceStockMap.set(cond.sfaa010, null)
            try {
              const res = await fetchSchedulableWorkOrders({
                sfaaent: cond.sfaaent, sfaasite: cond.sfaasite, sfaa010: cond.sfaa010,
                sfaastus: 'F,N', includeNoSourceStock: true
              })
              const master = res.data?.master ?? res.data?.data ?? []
              noSourceStockMap.set(cond.sfaa010,
                (Array.isArray(master) ? master : []).filter((o) => String(o.sfaadocno ?? '').trim() === '库存'))
            } catch (e) { noSourceStockMap.set(cond.sfaa010, []) }
          })()
        ])
      }))
      report(5 + Math.round(35 * Math.min(i + CONCURRENCY, condList.length) / Math.max(condList.length, 1)),
        `降级串行查询可排工单 ${Math.min(i + CONCURRENCY, condList.length)}/${condList.length}`)
      await nextTick()
    }
    // 降级路径也要清理所有来源组旧自动/占位行，否则无原配工单的旧库存行仍会占满额度
    const fallbackSourceGroups = condList.map(({ key }) => {
      const [itemNo, oNo, oSeq] = key.split('||')
      return { sfaa010: itemNo, sfaa022: oNo, sfaa023: oSeq, master: orderInfoMap.get(key) || [] }
    })
    await cleanAutoRowsForSourceGroups(fallbackSourceGroups)
  } else {
    // 2026-12-03 批量路径同样按所有来源组清理，不再只清有原配工单的组
    const serialSourceGroups = condList.map(({ key }) => {
      const [itemNo, oNo, oSeq] = key.split('||')
      return { sfaa010: itemNo, sfaa022: oNo, sfaa023: oSeq, master: orderInfoMap.get(key) || [] }
    })
    await cleanAutoRowsForSourceGroups(serialSourceGroups)
    report(40, `关联工单 & 候选工单查询完成 (${condList.length} 个 key, ${allItemNos.length} 个品号)`)
  }

  // 批量查已排数量 ypgds：按 订单号+订单序号+品号 去重，一次批量接口替代逐 key N 次串行请求
  // 2026-12-01 P0-1 优化：原 CONCURRENCY=4 串行循环改为一次 batchQueryOrderScheduledQty，
  // 把几百次 HTTP 降为 1 次，耗时砍 80% 以上；失败时降级回原串行逻辑
  const scheduledQtyMap = new Map() // 订单号||订单序号||品号 -> 已排数量(数字，查不到按 0)
  const orderKeySet = new Set()
  for (const row of rows) {
    const itemNo = row.itemNo || (row.level === 1 ? row.bmba001 : row.bmba003) || ''
    const k = `${row['订单号'] ?? ''}||${row['订单序号'] ?? ''}||${itemNo}`
    if (!orderKeySet.has(k)) orderKeySet.add(k)
  }
  const orderKeys = [...orderKeySet]
  // 从订单号||序号||品号 keys 中提取唯一的 {no, seq} 对传给批量接口
  const pairSet = new Set()
  const pairs = []
  for (const k of orderKeys) {
    const [oNo, oSeq] = k.split('||')
    const pairKey = `${oNo}||${oSeq}`
    if (!pairSet.has(pairKey)) { pairSet.add(pairKey); pairs.push({ no: oNo, seq: oSeq }) }
  }
  report(40, `批量查询已排数量 (${pairs.length} 个订单行)...`)
  // 2026-12-01 修复构建报错：同函数上方已有 const batchOk（批量工单查询标记），此处改名避免重复声明
  let scheduledQtyBatchOk = false
  try {
    const batchRes = await batchQueryOrderScheduledQty({
      sfahucent: form.enterpriseCode || '60',
      sfahucsite: form.site || 'NBYL',
      pairs
    })
    const list = batchRes.data?.list ?? []
    for (const it of list) {
      const k = `${it.sfahuc004 ?? ''}||${it.sfahuc005 ?? ''}||${it.sfahuc002 ?? ''}`
      scheduledQtyMap.set(k, toNumOrNull(it.ypgds) ?? 0)
    }
    // 批量接口未返回的 key 默认 0（防止后续遍历时 undefined）
    for (const k of orderKeys) {
      if (!scheduledQtyMap.has(k)) scheduledQtyMap.set(k, 0)
    }
    scheduledQtyBatchOk = true
  } catch (e) {
    console.warn('[onMoveToRight] batchQueryOrderScheduledQty 失败，降级串行:', e?.message)
  }
  // 降级兜底：批量接口挂了或后端未部署时，回退逐 key 串行（保证不阻塞业务）
  if (!scheduledQtyBatchOk) {
    for (let i = 0; i < orderKeys.length; i += CONCURRENCY) {
      const batch = orderKeys.slice(i, i + CONCURRENCY)
      await Promise.all(batch.map(async (k) => {
        const [oNo, oSeq, itemNo] = k.split('||')
        const qtyReq = {
          token: TOKEN,
          sfahucent: form.enterpriseCode || '60',
          sfahucsite: form.site || 'NBYL',
          sfahuc004: oNo,
          sfahuc005: oSeq,
          sfahuc002: itemNo
        }
        setReqJson('queryOrderScheduledQty', qtyReq)
        try {
          const res = await queryOrderScheduledQty(qtyReq)
          const ypgds = toNumOrNull(res.data?.ypgds)
          scheduledQtyMap.set(k, ypgds === null ? 0 : ypgds)
        } catch (e2) {
          scheduledQtyMap.set(k, 0)
        }
      }))
      report(40 + Math.round(30 * Math.min(i + CONCURRENCY, orderKeys.length) / Math.max(orderKeys.length, 1)),
        `降级串行查询已排数量 ${Math.min(i + CONCURRENCY, orderKeys.length)}/${orderKeys.length}`)
      await nextTick()
    }
  }
  report(70, `已排数量查询完成 (${orderKeys.length} 个 key)`)

  // 2026-12-03 原配工单排完后，剩余量也继续用可供应库存补：M1=SUM(inag008) - M2=SUM(sfakuc016 where 开工<预计开工)，
  // 批量一次查完；失败时降级为「无库存」继续走原有自由工单兜底，不阻塞排程。
  const availableStockMap = new Map()
  const stockPairs = []
  const stockPairSet = new Set()
  for (const row of rows) {
    const itemNo = row.itemNo || (row.level === 1 ? row.bmba001 : row.bmba003) || ''
    const orderNo = row['订单号'] ?? ''
    const orderSeq = row['订单序号'] ?? ''
    const ddkpsj = toNumOrNull(row.ddkpsj)
    if (ddkpsj !== null && ddkpsj <= 0) continue
    const done = scheduledQtyMap.get(`${orderNo}||${orderSeq}||${itemNo}`) ?? 0
    const need = toNumOrNull(row['订单需求用量'])
    if (need !== null && need - done <= 0) continue
    const demandDate4Stock = resolveDemandInfo(row).date
    const planStart = expectedStartOfRow(row, demandDate4Stock)
    if (!planStart || !itemNo) continue
    const pk = `${itemNo}||${planStart}`
    if (stockPairSet.has(pk) || stockPairs.length >= 500) continue
    stockPairSet.add(pk)
    stockPairs.push({ itemno: itemNo, planStart })
  }
  if (stockPairs.length) {
    try {
      const stockRes = await queryAvailableStockByItems({
        ent: form.enterpriseCode || '60', site: form.site || 'NBYL', pairs: stockPairs
      })
      for (const it of stockRes.data?.list ?? []) {
        availableStockMap.set(`${it.itemno ?? ''}||${it.planStart ?? ''}`, toNumOrNull(it.availqty) ?? 0)
      }
    } catch (e) {
      console.warn('[onMoveToRight] 可供应库存查询失败，跳过该层:', e?.message)
    }
  }

  let inserted = 0
  const blockedRows = []
  const addedRows = []
  for (let rowIdx = 0; rowIdx < rows.length; rowIdx++) {
    const row = rows[rowIdx]
    const itemNo = row.itemNo || (row.level === 1 ? row.bmba001 : row.bmba003) || ''
    const orderNo = row['订单号'] ?? ''
    const orderSeq = row['订单序号'] ?? ''
    const planQty = row['订单需求用量'] ?? ''
    // 已排数量（ypgds，无返回/NULL 按 0）；可排数量 = 订单需求量 - 已排数量
    const doneQty = scheduledQtyMap.get(`${orderNo}||${orderSeq}||${itemNo}`) ?? 0
    const needQty = toNumOrNull(planQty)
    const remainQty = needQty === null ? '' : needQty - doneQty
    // 订单需求量 - 已排数量 <= 0 说明已排完，禁止继续排程
    if (needQty !== null && remainQty <= 0) {
      blockedRows.push(`${orderNo}-${orderSeq}`)
      continue
    }
    // 成本中心：优先取左侧 BOM 行的 sfaa068，左侧为空时再用接口返回的 sfaa068 兜底
    const leftCostCenter = row.sfaa068 ?? ''
    // 成本中心名称：优先取左侧 BOM 行的 ooefl003
    const leftCostCenterName = row.ooefl003 ?? ''
    // 工单来源优先级（2026-11-27 调整）：
    //   ① 已关联工单（queryWorkOrderBySource）先入右表；
    //   ② 已关联工单数量不足以覆盖可排数量时，用剩余量继续自动匹配「库存+自由工单」补缺。
    //   原来「查到关联工单就直接用、不再补」会导致下拉里明明有自由工单仍留空明细，现已改为先关联后补缺。
    const qKey = `${itemNo}||${orderNo}||${orderSeq}`
    const infos = orderInfoMap.get(qKey) || []
    // 需求日期仍按「直接上阶开工 → 逐级向上 → 出货日期兜底」计算；
    // 2026-12-04 上级工单号改为直接上阶的完整工单号串（多张空格分隔），与需求日期来源解耦，每行算一次
    // 2026-12-09：上阶品号与上级工单号同源（直接父级 BOM 节点），一起取出供新行/重复行回填
    const { date: demandDate, parentWo, parentItem } = resolveDemandInfo(row)
    let list = []
    // 关联工单数量：优先 sfaa012（工单数量），为空回退 kpsl（库存/可排数量）
    const infoQty = (info) => {
      const s = String(info?.sfaa012 ?? '').trim()
      return toNumOrNull(s || info?.kpsl) ?? 0
    }
    let linkedLeft = Number(remainQty) || 0
    const linkedDocnos = new Set()
    for (const info of infos) {
      const q = infoQty(info)
      const fill = q >= linkedLeft ? linkedLeft : q
      const docno = String(info?.sfaadocno ?? '').trim()
      if (docno) linkedDocnos.add(docno)
      // _forceQty 只覆盖排程数量(sfahuc016)；工单数量列(sfahuc003/009)仍显示工单原始数量
      list.push({ ...info, _forceQty: fill })
      linkedLeft -= fill
    }
    // 2026-12-03 原配工单排完后，剩余量继续用可供应库存排；不够再继续走自由工单 A/B/C
    if (linkedLeft > 0) {
      const planStart = expectedStartOfRow(row, demandDate)
      const avail = availableStockMap.get(`${itemNo}||${planStart}`) ?? 0
      if (avail > 0) {
        const fill = Math.min(avail, linkedLeft)
        list.push({
          sfaadocno: '可供应库存',
          sfaa019: planStart,
          sfaa020: String(row.sfaa020 ?? '').trim().slice(0, 10),
          sfaa012: String(fill),
          kpsl: String(fill),
          _autoMatch: true,
          _forceQty: fill
        })
        linkedLeft -= fill
      }
    }
    // 关联工单/可供应库存不足：用剩余数量继续自动补；已关联工单号传入排除，避免重复选同一张工单
    if (linkedLeft > 0) {
      const candidates = schedCandidatesMap.get(qKey) || []
      // 2026-12-03 可供应库存不足时继续匹配计划档库存行（先来源一致，再其它/无来源），不再过滤
      const noSourceStocks = noSourceStockMap.get(itemNo) || []
      const adapted = buildAutoMatchInfos(candidates, demandDate, linkedLeft, noSourceStocks, linkedDocnos, orderNo, orderSeq)
      // 已有关联行时，不再把自动适配最后留下的空明细 {} 追加进去（空明细只在完全没有任何工单时才建）
      for (const info of adapted) {
        if (info && Object.keys(info).length) list.push(info)
      }
    }
    if (!list.length) list = [{}]
    for (const info of list) {
      // 工单数量：优先取关联返回 sfaa012，为空再回退可排数量 kpsl
      //   （库存行 sfaa012='' 、数量在 kpsl，故不能直接用 ?? 回退，要跳过空串）
      const qty = String(info.sfaa012 ?? '').trim() ? info.sfaa012 : (info.kpsl ?? '')
      const newRow = {
        sfahucdocno: form.orderNo,
        sfahucseq: String(nextSeq),
        sfahuc004: orderNo,
        sfahuc005: orderSeq,
        sfahuc002: itemNo,
        sfahuc011: planQty,
        // 以下字段取自 /querySchedulableWorkOrders 返回
        sfahuc001: info.sfaadocno ?? '',    // 工单号
        sfahuc006: toDateStr(info.sfaa019), // 预计开工日期
        sfahuc007: toDateStr(info.sfaa020), // 预计完工日期
        sfahuc022: demandDate,              // 需求日期（直接上阶工单开工日期，逐级向上，兜底出货日期）
        deliveryDate: toDateStr(row.xmdd011), // 订单交期（保留字段）
        sfahuc025: parentWo,                // 上级工单号（2026-12-04，直接上阶工单号串；多张空格分隔）
        // 2026-12-09 新列：上阶品号取 BOM 直接父节点品号，与 sfahuc025 用同一份计算结果；
        // 坑点：只写 025 不写 029 会导致手动展开的行品号为空，和批处理展开口径不一致。
        sfahuc029: parentItem,
        sfahuc026: String(row.level ?? ''), // BOM层级（2026-11-26，加入右表时从左侧 BOM 树的 level 带入）
        sfahuc028: '',                      // 需求数量：前端展开不带值，由批处理提交写入逐阶计算结果
        imaf013: row.imaf013 ?? '',         // 补货策略：日期调整按 ooemuc_t 取前置/预留天数（采购件取上阶成本中心）
        sfahuc008: leftCostCenter || info.sfaa068 || '', // 成本中心（左侧优先）
        costCenterName: leftCostCenterName || info.ooefl003 || '', // 成本中心名称（仅展示，不提交）
        sfahuc003: qty,                     // 工单数量（= 可排数量 kpsl）
        sfahuc009: qty,                     // 工单数量（显示列）
        // 排程数量：2026-11-27 起「已关联工单」和「自动匹配行」都带 _forceQty（按剩余需求逐行封顶），
        //   避免关联工单多张时合计超过可排数量；仅极少数无 _forceQty 的旧数据才回退 min(订单需求量, 工单数量)
        sfahuc016: info._forceQty !== undefined ? String(info._forceQty) : (() => {
          const demand = Number(planQty) || 0
          const work = Number(qty) || 0
          return demand >= work ? work : demand
        })(),
        // 是否计划排程自动匹配：命中库存/自由工单的行写 Y，保存落 sfahuc023（用户 2026-11-20 口径）
        sfahuc023: info._autoMatch ? 'Y' : '',
        sfaa049: info.sfaa049 ?? '',        // 已发料套数（显示列，随工单信息带入）
        sfaa050: info.sfaa050 ?? '',        // 已入库数量（显示列，随工单信息带入）
        sfahuc010: '',
        itemName: row.imaal003 ?? '',   // 品名（左侧 BOM 行直接带出，缺省时再查 /searchItemDesc）
        orderSchedulableQty: calcOrderSchedulableQty(needQty, doneQty), // 可排数量（<0 显示 0）
        _woOptions: null,
        _woLoading: false,
        // 用户 2026-11-20 口径：工单号一律可编辑（含关联带回工单号的行、库存行），不再因带回工单号而只读。
        //   设 false 走 el-select 下拉分支，展开时由 ensureWorkOrderOptions 加载候选供改选。
        _woLocked: false
      }
      // 2026-11-27 批量展开：层级1行用主表开工/完工日期覆盖（键=订单号||品号），主表日期为空则不覆盖
      if (topDates && Number(row.level) === 1) {
        const d = topDates.get(`${orderNo}||${itemNo}`)
        if (d && d.start) newRow.sfahuc006 = d.start
        if (d && d.end) newRow.sfahuc007 = d.end
        if (d && d.delivery) newRow.deliveryDate = d.delivery
      }
      // 2026-11-27 不允许重复加入：右表已有同「工单号+品号」的行（含本批次刚加入的行）直接跳过，
      // 与后端 /saveSfahuc 主键口径保持一致，避免保存时两张 UI 行被合并成一条 UPDATE。
      const dupKey = woItemKey(newRow.sfahuc001, newRow.sfahuc002, newRow.sfahuc004, newRow.sfahuc005)
      if (dupKey && existingWoItemRows.has(dupKey)) {
        const existRow = existingWoItemRows.get(dupKey)
        // 2026-12-04 口径补丁：重复行不重复插入，但要把本次按「直接父级」算出的 sfahuc025 回填到库内旧行，
        // 否则旧数据一直保留旧值（界面看到的还是老的上阶工单号）。回填后该行变成脏行，点保存即落库。
        // 2026-12-09：同一份计算结果里的上阶品号 sfahuc029 也要回填；025 没变但 029 变了同样要落库。
        if (existRow && String(existRow.sfahuc025 ?? '') !== String(newRow.sfahuc025 ?? '')) {
          existRow.sfahuc025 = newRow.sfahuc025
        }
        if (existRow && String(existRow.sfahuc029 ?? '') !== String(newRow.sfahuc029 ?? '')) {
          existRow.sfahuc029 = newRow.sfahuc029
        }
        skippedDup.push(`${String(newRow.sfahuc001).trim()}-${itemNo}`)
        continue
      }
      if (dupKey) existingWoItemRows.set(dupKey, newRow)
      scheduledList.value.push(newRow)
      addedRows.push(newRow)
      nextSeq++
      inserted++
    }
    newKeys.add(`${orderNo}||${orderSeq}||${itemNo}`)
    report(70 + Math.round(30 * (rowIdx + 1) / rows.length), `加入排程 ${rowIdx + 1}/${rows.length}`)
    if (rowIdx % 5 === 0) await nextTick()
  }
  scheduledKeys.value = newKeys
  // 右表分页：自动跳到新增首行所在页，让用户立刻看到刚加入排程的行
  if (addedRows.length) {
    const idx = scheduledList.value.indexOf(addedRows[0])
    if (idx >= 0) rightPage.value = Math.floor(idx / rightPageSize) + 1
  }
  // 取消勾选
  leftCheckedIds.value = new Set()
  // 逐行加载工单下拉（sfaa010 = 品号）并回填默认值（不阻塞提示）
  Promise.all(addedRows.map((r) => ensureWorkOrderOptions(r)))
  // 品名缺失时按品号查 /searchItemDesc 补齐（不阻塞提示）
  Promise.all(addedRows.map((r) => ensureItemName(r)))
  if (!opts.silent) {
    if (blockedRows.length) {
      ElMessage.warning(`订单项 ${blockedRows.join('、')} 已排完，未加入排程`)
    }
    if (skippedDup.length) {
      ElMessage.info(`已跳过 ${skippedDup.length} 行重复排程（工单号+品号已存在）：${skippedDup.slice(0, 5).join('、')}${skippedDup.length > 5 ? '…' : ''}`)
    }
    if (inserted) {
      ElMessage.success(`已加入 ${inserted} 行到排程明细`)
    }
  }
  report(100, `已加入 ${inserted} 行到排程明细`)
  return inserted
}

/**
 * 右侧勾选的行 ← 移出（仅前端移除，不调接口）。
 */
const onMoveToLeft = async () => {
  if (!rightSelectedRows.value.length) {
    ElMessage.warning('请先在右侧明细表勾选要撤销的行')
    return
  }
  try {
    await ElMessageBox.confirm('确认删除选择的记录', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch (e) {
    // 取消/关闭：不执行移除
    return
  }
  // 只删除当前勾选的那几行（按行对象比对，避免误删同 订单号+订单序号+品号 的其它行）
  const removeSet = new Set(rightSelectedRows.value)
  const removedCount = removeSet.size
  // 记录待删除的明细（保存时调 /deleteSfahuc 真正从数据库删除）
  for (const r of rightSelectedRows.value) {
    pendingDeleteList.value.push({
      sfahucent: form.enterpriseCode || '60',
      sfahucsite: form.site || 'NBYL',
      sfahuc001: r.sfahuc001 ?? '', // 工单号
      sfahuc002: r.sfahuc002 ?? '', // 品号
      sfahuc008: r.sfahuc008 ?? '', // 成本中心
      sfahuc004: r.sfahuc004 ?? '', // 订单号
      sfahuc005: r.sfahuc005 ?? '', // 订单序号
      sfahucseq: r.sfahucseq ?? '',  // 项次（审核校验失败时提示用）
      sfahucstus: r.sfahucstus ?? '',// 状态码：Y=已审核，保存时禁止删除
      _row: r                        // 原行对象：校验失败时恢复到右表
    })
  }
  scheduledList.value = scheduledList.value.filter(r => !removeSet.has(r))
  // 重新计算命中集合
  const keys = new Set()
  for (const r of scheduledList.value) {
    keys.add(`${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`)
  }
  scheduledKeys.value = keys
  rightSelectedRows.value = []
  rightTableRef.value?.clearSelection?.()
  ElMessage.success(`已撤销 ${removedCount} 行`)
}

/**
 * 仅提交“有变化”的行：加载到右侧表时为每行存一份保存字段的快照 _origin；
 * 新插入（点 > ）的行没有 _origin，恒视为脏行；编辑后与快照不同的行也视为脏行。
 */
// sfahuc023：是否计划排程自动匹配（Y/N），随行保存（用户 2026-11-20 口径）
// 2026-12-09：sfahuc029 加入脏行判定，否则重复行只回填了 029 也不会被判定为需保存
const SAVE_FIELDS = ['sfahuc001', 'sfahuc002', 'sfahucdocno', 'sfahucseq', 'sfahuc003', 'sfahuc004', 'sfahuc005', 'sfahuc006', 'sfahuc007', 'sfahuc008', 'sfahuc009', 'sfahuc010', 'sfahuc011', 'sfahuc016', 'sfahuc022', 'sfahuc023', 'sfahuc025', 'sfahuc029', 'sfahuc026', 'sfahuc028']
const saveFieldsOf = (r) => {
  const o = {}
  for (const k of SAVE_FIELDS) o[k] = r?.[k] ?? ''
  return o
}
const isRowDirty = (r) => {
  if (!r || !r._origin) return true // 新插入的行（未从库加载）一律提交
  const cur = saveFieldsOf(r)
  for (const k of SAVE_FIELDS) {
    if (String(cur[k] ?? '') !== String(r._origin[k] ?? '')) return true
  }
  return false
}

/**
 * 行「差异数量」文案：本次排程数量相对加载快照（_origin）的改动量。
 * 用于保存报错时提示用户该行到底改了多少，便于快速定位问题（用户 2026-11-20 口径：报错时显示差异数量）。
 * 新插入行无快照，差异即其当前排程数量。
 */
const qtyDiffTextOf = (row) => {
  if (!row) return ''
  const cur = Number(row.sfahuc016 ?? 0)
  const oldRaw = row._origin?.sfahuc016
  if (oldRaw === undefined || oldRaw === null || oldRaw === '') {
    return `新增排程数量 ${cur}`
  }
  const old = Number(oldRaw)
  const diff = cur - old
  if (!Number.isFinite(diff) || diff === 0) return ''
  return `排程数量 ${old} → ${cur}（差异 ${diff > 0 ? '+' : ''}${diff}）`
}

/** 右表「排程数量」输入框 ref（按行对象索引），用于超量确认取消后定位光标 */
const qtyInputRefs = new Map()
const setQtyInputRef = (el, row) => {
  if (el && row) qtyInputRefs.set(row, el)
  else if (row) qtyInputRefs.delete(row)
}
const focusQtyInput = (row) => {
  if (!row) return
  // 右表分页：保存失败的行可能不在当前页，先翻到它所在页再定位排程数量输入框
  const idx = scheduledList.value.indexOf(row)
  if (idx >= 0) {
    const page = Math.floor(idx / rightPageSize) + 1
    if (page !== rightPage.value) rightPage.value = page
  }
  nextTick(() => {
    rightTableRef.value?.setCurrentRow?.(row)
    const input = qtyInputRefs.get(row)?.$el?.querySelector('input')
    if (input) {
      input.focus()
      input.select?.()
    } else {
      ElMessage.warning('请手动修改该行的排程数量')
    }
  })
}

/**
 * 保存：将右侧明细表“有变化”的行提交到后端 /saveSfahuc，未变化的行不发请求。
 * 请求体：{ sfahucent, sfahucsite, list:[{ sfahuc001+sfahuc002 为主键, ... }] }
 */
const onSaveSchedule = async (opts = {}) => {
  // 2026-11-27 自动调整适配生产日期走 skipRefresh：日期只在内存里改、保存成功后本地快照即可，
  // 不再整批重查明细+补品名/成本中心/可排数量（这是该按钮慢的主因）
  const skipRefresh = !!opts.skipRefresh
  clearErrorRows() // 每次保存先清除上一次的错误标黄
  const rowByNo = new Map() // 右表行号 → 行对象，保存失败时定位/标黄
  // 仅提交“有变化”的行（与加载快照比对），新插入行无快照恒为脏行
  const changed = scheduledList.value.filter(isRowDirty)
  // 2026-11-27 行号映射一次建好：原来 payload 里逐行 indexOf 是 O(n²)，右表几百行时也会拖慢保存
  const rowNoMap = new Map()
  scheduledList.value.forEach((r, i) => { if (r) rowNoMap.set(r, String(i + 1)) })
  if (!changed.length && !pendingDeleteList.value.length) {
    ElMessage.warning('没有发生变化的行，无需保存')
    return
  }
  // 启动保存进度条（阶段百分比 + 等待期爬升），整段流程无论成功/失败都要在 finally 收尾关闭
  startSaveProgress()
  setSaveStage(5, '正在准备保存...')
  // 点 < 撤销的行若已审核（sfahucstus='Y'）则禁止删除：提示对应项次，并恢复所有待删除行，
  // 避免界面已移除但数据库里还在的状态不一致（本次保存整体中止）
  const auditedDeletes = pendingDeleteList.value.filter(d => String(d.sfahucstus ?? '').trim().toUpperCase() === 'Y')
  if (auditedDeletes.length) {
    const restored = new Set()
    for (const d of pendingDeleteList.value) {
      if (d._row && !restored.has(d._row)) {
        scheduledList.value.push(d._row)
        restored.add(d._row)
      }
    }
    pendingDeleteList.value = []
    rightSelectedRows.value = []
    const keys = new Set()
    for (const r of scheduledList.value) {
      keys.add(`${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`)
    }
    scheduledKeys.value = keys
    ElMessage.error(`项次 ${auditedDeletes.map(d => d.sfahucseq || '-').join('、')} 已审核 禁止删除`)
    failSaveProgress()
    return
  }
  try {
    // 先处理点 < 移除的记录：一次批量删除（原来每行一个 HTTP 请求）
    if (pendingDeleteList.value.length) {
      setSaveStage(10, `正在删除 ${pendingDeleteList.value.length} 条已撤销明细...`)
      const delList = pendingDeleteList.value
      pendingDeleteList.value = []
      let failedCount = 0
      try {
        const res = await batchDeleteSfahuc(delList)
        failedCount = res.data?.failedCount ?? 0
      } catch (e) {
        console.warn('[onSaveSchedule] 批量删除失败，降级逐条删除:', e?.message)
        const results = await Promise.all(delList.map((cond) => deleteSfahucSchedule(cond)))
        failedCount = results.filter(r => r.data?.success === false || r.data?.code === 'E').length
      }
      if (failedCount) {
        ElMessage.error(`删除已移除明细失败 ${failedCount} 条，其余继续保存`)
      }
    }
    // 2026-12-01 计划日期落库 sfahuc027：右表行按 订单号+序号(+品号) 从主计划档取 sfaguc013(计划日期)；
    // 主计划档没配日期时沿用右表行已有的 sfahuc027（后端「有值才更新」，传空不会覆盖库里原值）
    const planDateByKey = new Map()
    const planDateByPair = new Map()
    for (const p of planList.value) {
      const d = toDateStr(p.sfaguc013)
      if (!d) continue
      const no = String(p.sfaguc002 ?? '').trim()
      const seq = String(p.sfaguc005 ?? '').trim()
      const item = String(p.sfaguc006 ?? '').trim()
      if (no && seq && item && !planDateByKey.has(`${no}||${seq}||${item}`)) planDateByKey.set(`${no}||${seq}||${item}`, d)
      if (no && seq && !planDateByPair.has(`${no}||${seq}`)) planDateByPair.set(`${no}||${seq}`, d)
    }
    const planDateOf = (r) => {
      const no = String(r.sfaguc004 ?? '').trim()
      const seq = String(r.sfahuc005 ?? '').trim()
      const item = String(r.sfahuc002 ?? '').trim()
      return planDateByKey.get(`${no}||${seq}||${item}`)
        || planDateByPair.get(`${no}||${seq}`)
        || toDateStr(r.sfahuc027)
        || ''
    }
    // 仅把有变化的行发给后端；未变化行不进入请求体
    const payload = changed.map(r => ({
      // 右表行号（1 起），仅用于保存失败时提示「第几行」，后端不落库
      _rowNo: (() => {
        const no = rowNoMap.get(r) || String(scheduledList.value.indexOf(r) + 1)
        rowByNo.set(no, r)
        return no
      })(),
      sfahuc001: r.sfahuc001,
      sfahuc002: r.sfahuc002,
      sfahucdocno: r.sfahucdocno ?? '',
      sfahucseq: r.sfahucseq ?? '',
      sfahuc003: r.sfahuc003 ?? '',
      sfahuc004: r.sfahuc004 ?? '',
      sfahuc005: r.sfahuc005 ?? '',
      sfahuc006: toDateTimeStr(r.sfahuc006), // 日期时间型 YYYY-MM-DD HH:mm:ss
      sfahuc007: toDateTimeStr(r.sfahuc007), // 日期时间型 YYYY-MM-DD HH:mm:ss
      sfahuc022: toDateStr(r.sfahuc022),     // 需求日期（日期型 YYYY-MM-DD）
      sfahuc008: r.sfahuc008 ?? '',
      sfahuc009: r.sfahuc009 ?? '',
      sfahuc010: r.sfahuc010 ?? '',
      sfahuc011: r.sfahuc011 ?? '',
      sfahuc016: r.sfahuc016 ?? '',
      sfahuc023: r.sfahuc023 ?? '',  // 是否计划排程自动匹配（Y/N）
      sfahuc025: r.sfahuc025 ?? '',  // 上级工单号（2026-12-04，直接上阶完整工单号串）
      sfahuc029: r.sfahuc029 ?? '',  // 上阶品号（2026-12-09 新列，随上级工单号一起保存）
      sfahuc026: r.sfahuc026 ?? '',  // BOM层级（2026-11-26，加入右表时从左侧 level 带入）
      sfahuc028: r.sfahuc028 ?? '',  // 需求数量（2026-12-04，批处理逐阶计算结果）
      sfahuc027: planDateOf(r)       // 2026-12-01 计划日期（取自主计划档 sfaguc013，落库 sfahuc_t.sfahuc027）
    }))
    if (payload.length) {
      // 超量 10 个以内后端返回 OVER_LIMIT：询问用户，确认则带 confirmOverSchedule 重提交；
      // 取消则把光标定位到对应行的排程数量输入框
      const submit = async (confirmed) => {
        setSaveStage(20, `正在提交 ${payload.length} 行到服务器...`)
        const res = await saveSfahucSchedule(payload, confirmed)
        const data = res.data ?? {}
        if (data.code === 'OVER_LIMIT') {
          let goOn = false
          try {
            await ElMessageBox.confirm(data.message || '排程数量超出订单需求数量，是否继续保存？', '排程数量超量', {
              confirmButtonText: '继续保存',
              cancelButtonText: '返回修改',
              type: 'warning'
            })
            goOn = true
          } catch (e) { goOn = false }
          if (goOn) return await submit(true)
          // 用户选择返回修改：标黄该行并把光标定位到排程数量
          const errRow = rowByNo.get(String(data.rowNo ?? ''))
          markErrorRow(errRow)
          focusQtyInput(errRow)
          failSaveProgress()
          return false
        }
        if (data.success === false || data.code === 'E') {
          const errRow = rowByNo.get(String(data.rowNo ?? ''))
          markErrorRow(errRow)
          focusQtyInput(errRow)
          // 报错时附带该行的差异数量（用户 2026-11-20 口径），便于用户知道这行改了多少、快速定位问题
          const diffText = qtyDiffTextOf(errRow)
          ElMessage.error('保存失败: ' + (data.message || '未知错误') + (diffText ? '；' + diffText : ''))
          failSaveProgress()
          return false
        }
        ElMessage.success(`已保存 ${payload.length} 行排程明细（共 ${scheduledList.value.length} 行，跳过 ${scheduledList.value.length - payload.length} 行未变化）`)
        // 后端对超出订单需求的排程量做了自动扣减（小量行优先），这里明确告知用户哪些行被改小，
        // 避免用户误以为自己提交的数量原样落库（用户 2026-11-20 口径）
        if (data.deductMessage) {
          ElMessageBox.alert(data.deductMessage, '排程数量已自动扣减', {
            confirmButtonText: '我知道了',
            type: 'warning'
          }).catch(() => {})
        }
        return true
      }
      if (!(await submit(false))) return
      // 2026-11-27 自动调整日期快速路径：保存成功即认为本地值与库内一致，
      // 只刷新脏行快照，不再 batchQuerySfahuc/fillLoadedRowExtras
      if (skipRefresh) {
        for (const r of changed) r._origin = saveFieldsOf(r)
        finishSaveProgress('保存完成')
        return
      }
    } else {
      ElMessage.success('已删除撤销的明细')
    }
    // 保存后刷新（2026-11-26 修复）：原来无参 loadScheduled() 会拉回 sfahuc_t 全表（388 行），
    // 把批量展开后当前右表仅 2 页的范围冲掉。改为按「当前右表出现的订单号+序号」逐个 append 重查，
    // 只覆盖这些订单的行、保留当前展开范围；单个订单展开仍走 loadBomAndSchedule 刷新中间 BOM。
    setSaveStage(90, '保存成功，正在刷新明细数据...')
    if (selectedOrderNo.value) {
      await loadBomAndSchedule(selectedOrderNo.value, selectedOrderSeq.value)
    } else {
      // 收集当前右表的 订单号+序号 组合（去重）
      const orderKeys = new Map()
      for (const r of scheduledList.value) {
        const no = String(r.sfahuc004 ?? '').trim()
        const seq = String(r.sfahuc005 ?? '').trim()
        if (no) orderKeys.set(`${no}||${seq}`, [no, seq])
      }
      if (orderKeys.size) {
        // 一次批量查询刷新（原来逐订单串行 loadScheduled）；失败时降级串行，保证不阻塞
        const pairs = [...orderKeys.values()].map(([no, seq]) => ({ no, seq }))
        let refreshed = false
        rightLoading.value = true
        try {
          const res = await batchQuerySfahuc({ pairs })
          const master = res.data?.master ?? []
          const loaded = (Array.isArray(master) ? master : []).map((r) => {
            const row = {
              ...r,
              sfahuc006: toDateStr(r.sfahuc006),
              sfahuc007: toDateStr(r.sfahuc007),
              sfahuc022: toDateStr(r.sfahuc022),
              _woOptions: null,
              _woLoading: false
            }
            row._origin = saveFieldsOf(row)
            return row
          })
          const rowKey = (r) => `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`
          const merged = new Map()
          for (const r of scheduledList.value) merged.set(rowKey(r), r)
          for (const r of loaded) merged.set(rowKey(r), r)
          scheduledList.value = Array.from(merged.values())
          scheduledList.value.sort((a, b) => String(a?.sfahuc002 ?? '').localeCompare(String(b?.sfahuc002 ?? ''), 'zh-CN', { numeric: true }))
          rightPage.value = 1
          scheduledKeys.value = new Set(scheduledList.value.map(r => rowKey(r)))
          await fillLoadedRowExtras()
          refreshed = true
        } catch (e) {
          console.warn('[onSaveSchedule] 批量刷新失败，降级逐订单刷新:', e?.message)
        } finally {
          rightLoading.value = false
        }
        if (!refreshed) {
          // 降级：按订单串行刷新（库内最新值按主键覆盖当前行，不引入范围外订单）
          for (const [no, seq] of orderKeys.values()) {
            await loadScheduled(no, seq, { append: true })
          }
        }
      }
    }
    // 全部完成：进度条到 100 并短暂展示后关闭
    finishSaveProgress('保存完成')
  } catch (err) {
    const errData = err.response?.data ?? {}
    const errRow = errData.rowNo ? rowByNo?.get(String(errData.rowNo)) : null
    markErrorRow(errRow)
    if (errRow) focusQtyInput(errRow)
    // 异常兜底分支同样显示差异数量（用户 2026-11-20 口径），保证任何报错都能看到改了多少
    const diffText = qtyDiffTextOf(errRow)
    ElMessage.error('保存失败: ' + (errData.message || err.message) + (diffText ? '；' + diffText : ''))
    failSaveProgress()
  }
}

/**
 * 自动调整适配生产日期：按 BOM 层级自上而下调整右表工单的预计开工/完工日期。
 * 口径（2026-12-08 用户确认）：
 *  - 以「层级=1」(sfahuc026='1') 的行作为上级基准，同订单(订单号+序号)下层级 2/3/4 为下阶；工单号='库存' 跳过。
 *  - 优先查「成本中心对应的前置日期设置」ooemuc_t：成本中心 + 补货策略（采购件取上阶成本中心）
 *    → A1前置天数(ooemuc002) / A2预留天数(ooemuc004)：
 *      sfahuc022 = sfahuc007 = 上阶开工 - A2；sfahuc006 = 上阶开工 - A2 - A1。
 *      层级1（无上级工单号）按主计划完工：sfahuc006 = 主计划完工(sfaguc010) - A2 - A1，
 *      sfahuc007/sfahuc022 = 主计划完工(sfaguc010) - A2；
 *      调整后的层级1日期作为下阶推算基准。
 *  - ooemuc_t 没有该成本中心+补货策略的配置时，回退原规则：
 *      A10/A26 → 需求/完工=上阶开工、开工=上阶开工-15天；上下阶同为 A30 → 开工/完工对齐上阶。
 * 作用范围：仅 scheduledList.value 当前内存行；查配置失败也不阻断，按原规则处理。
 */
const adjustScheduleDatesByBomLevel = async () => {
  const COST_A30 = 'A30'
  const RULE2_COST_CENTERS = new Set(['A10', 'A26'])
  const LEAD_DAYS = 15
  const result = { changed: 0, skipped: 0, noTop: 0 }
  const ent = form.enterpriseCode || '60'
  const site = form.site || 'NBYL'

  // 1) ooemuc_t：key=成本中心||补货策略，value={a1:前置天数, a2:预留天数}
  const leadCfg = new Map()
  try {
    const res = await queryOoemuc({ ent, site })
    if (res.data?.success !== false) {
      for (const c of res.data?.list ?? []) {
        const cc = String(c.costCenter ?? '').trim().toUpperCase()
        const st = String(c.strategy ?? '').trim()
        if (!cc || !st) continue
        leadCfg.set(`${cc}||${st}`, {
          a1: Number(c.leadDays ?? 0) || 0,
          a2: Number(c.reserveDays ?? 0) || 0
        })
      }
    }
  } catch (e) { /* 配置查询失败：继续用原规则 */ }

  // 2) 从数据库加载的右表行没有 imaf013，按品号一次批量补齐补货策略
  const strategyByItem = new Map()
  try {
    const missing = [...new Set(scheduledList.value
      .filter(r => !String(r.imaf013 ?? '').trim())
      .map(r => String(r.sfahuc002 ?? '').trim())
      .filter(Boolean))]
    if (missing.length) {
      const res = await batchQueryItemInfo({ ent, site, items: missing })
      for (const it of res.data?.list ?? []) {
        const item = String(it.itemno ?? '').trim()
        if (item) strategyByItem.set(item, String(it.imaf013 ?? '').trim())
      }
    }
  } catch (e) { /* 补货策略缺失：按本行成本中心继续尝试匹配配置 */ }

  // 3) 主计划层级1完工日期（sfaguc010），键=订单号||品号
  const planEndByPlan = new Map()
  for (const p of planList.value) {
    planEndByPlan.set(`${p.sfaguc002 ?? ''}||${p.sfaguc006 ?? ''}`, toDateStr(p.sfaguc010))
  }

  // 4) 按 订单号+序号 分组推算
  const groups = new Map()
  for (const row of scheduledList.value) {
    const k = `${row.sfahuc004 ?? ''}||${row.sfahuc005 ?? ''}`
    if (!groups.has(k)) groups.set(k, [])
    groups.get(k).push(row)
  }

  for (const rows of groups.values()) {
    // 2026-12-09：阶层1且无上级工单号，按主计划完工减 A2 预留天数、A1 前置天数调整
    for (const r of rows) {
      if (String(r.sfahuc026 ?? '').trim() !== '1' || String(r.sfahuc001 ?? '').trim() === '库存') continue
      if (String(r.sfahuc025 ?? '').trim()) continue
      const planEnd = toDateStr(planEndByPlan.get(`${r.sfahuc004 ?? ''}||${r.sfahuc002 ?? ''}`))
      const rCc = String(r.sfahuc008 ?? '').trim().toUpperCase()
      const rStrategy = String(r.imaf013 ?? '').trim() || strategyByItem.get(String(r.sfahuc002 ?? '').trim()) || ''
      const rCfg = leadCfg.get(`${rCc}||${rStrategy}`)
      if (!rCfg || !parseYMDDate(planEnd)) continue
      const dEnd = parseYMDDate(planEnd)
      dEnd.setDate(dEnd.getDate() - rCfg.a2)
      const dStart = parseYMDDate(planEnd)
      dStart.setDate(dStart.getDate() - rCfg.a2 - rCfg.a1)
      r.sfahuc006 = formatYMDDate(dStart)
      r.sfahuc007 = formatYMDDate(dEnd)
      r.sfahuc022 = r.sfahuc007
      result.changed++
    }
    // 基准行：取第一条层级1非库存、且已有开工日的行（用调整后的日期）
    const top = rows.find(r => String(r.sfahuc026 ?? '').trim() === '1'
      && String(r.sfahuc001 ?? '').trim() !== '库存'
      && !!toDateStr(r.sfahuc006))
    if (!top) { result.noTop++; continue }

    const topStart = toDateStr(top.sfahuc006)
    const topEnd = toDateStr(top.sfahuc007)
    const topCc = String(top.sfahuc008 ?? '').trim().toUpperCase()

    for (const row of rows) {
      if (row === top) continue
      if (String(row.sfahuc001 ?? '').trim() === '库存') { result.skipped++; continue }
      const level = Number(String(row.sfahuc026 ?? '').trim())
      if (!(level > 1)) continue
      const cc = String(row.sfahuc008 ?? '').trim().toUpperCase()
      const strategy = String(row.imaf013 ?? '').trim() || strategyByItem.get(String(row.sfahuc002 ?? '').trim()) || ''
      // 采购件的成本中心取上阶，其余取本行
      const lookupCc = strategy === '1' ? topCc : cc
      const cfg = leadCfg.get(`${lookupCc}||${strategy}`)

      let start = null, end = null, demand = null
      if (cfg && parseYMDDate(topStart)) {
        const dEnd = parseYMDDate(topStart)
        dEnd.setDate(dEnd.getDate() - cfg.a2)
        demand = formatYMDDate(dEnd)
        end = demand
        const dStart = parseYMDDate(topStart)
        dStart.setDate(dStart.getDate() - cfg.a2 - cfg.a1)
        start = formatYMDDate(dStart)
      } else if (RULE2_COST_CENTERS.has(cc)) {
        const d = parseYMDDate(topStart)
        if (!d) continue
        d.setDate(d.getDate() - LEAD_DAYS)
        demand = topStart
        end = topStart
        start = formatYMDDate(d)
      } else if (topCc === COST_A30 && cc === COST_A30) {
        start = topStart
        end = topEnd
      }
      if (!start && !end && !demand) continue

      if (start) row.sfahuc006 = start
      if (end) row.sfahuc007 = end
      if (demand) row.sfahuc022 = demand
      result.changed++
    }
  }
  return result
}

/** 右表工具栏按钮：自动调整适配生产日期，调整后直接保存落库并回写 sfaa_t */
const onAutoAdjustDates = async () => {
  if (!scheduledList.value.length) {
    ElMessage.warning('右表没有排程明细，无需调整')
    return
  }
  try {
    await ElMessageBox.confirm(
      `将按 BOM 层级自上而下调整【当前右表 ${scheduledList.value.length} 行】的预计开工/完工日期（库存工单跳过），不会影响未展开到右表的其它记录；调整后自动保存。是否继续？`,
      '自动调整适配生产日期',
      { confirmButtonText: '开始调整', cancelButtonText: '取消', type: 'warning' }
    )
  } catch (e) { return }

  const r = await adjustScheduleDatesByBomLevel()
  if (!r.changed) {
    ElMessage.warning(`没有需要调整的行（无层级1基准 ${r.noTop} 组，跳过库存 ${r.skipped} 行）`)
    return
  }
  // 直接走统一保存流程；2026-11-27 起跳过保存后的整批重查/补列，日期只在本地快照化
  await onSaveSchedule({ skipRefresh: true })
}

/**
 * 右键菜单：在左右明细表任意行上点右键弹出，包含两个命令
 *   1. 显示订单展开详情  2. 显示订单排程
 */
const ctxMenu = reactive({ visible: false, x: 0, y: 0, row: null })

/** el-table 的 row-contextmenu：(row, column, event) */
const onRowContextMenu = (row, column, event) => {
  event.preventDefault()
  ctxMenu.row = row
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}

/** 面板级右键：点到空白区域（非数据行）也弹菜单；数据行由 @row-contextmenu 负责，此处跳过 */
const onTableContextMenu = (event) => {
  // 点到数据行时交给 row-contextmenu 处理，避免重复打开
  if (event.target?.closest?.('.el-table__row')) return
  event.preventDefault()
  ctxMenu.row = null // 空白区无关联行，菜单命令均为面板布局类（不依赖行数据）
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}

const closeCtxMenu = () => {
  ctxMenu.visible = false
}

/** Esc 关闭右键菜单 */
const onEscClose = (e) => {
  if (e.key === 'Escape') closeCtxMenu()
}

/** 从左右任一侧的行中取出 订单号 / 订单序号 / 品号 */
const pickRowKeys = (row) => {
  if (!row) return { orderNo: '', orderSeq: '', itemNo: '' }
  const orderNo = row['订单号'] ?? row.sfahuc004 ?? ''
  const orderSeq = row['订单序号'] ?? row.sfahuc005 ?? ''
  const itemNo = row.itemNo ?? row.sfahuc002 ?? (row.level === 1 ? row.bmba001 : row.bmba003) ?? ''
  return { orderNo, orderSeq, itemNo }
}

/* ---- 命令 1：显示订单展开详情 ----
 *  收起右侧排程明细表、展开中间 BOM 工单表并铺满整个区域（不留 5px 残留）。 */
const onCtxOrderDetail = () => {
  middleCollapsed.value = false
  rightCollapsed.value = true
  ElMessage.success('已切换：BOM 工单表最大化')
}

/* ---- 命令 2：显示订单排程 ----
 *  收起中间 BOM 工单表、展开右侧排程明细表占满其余宽度（不留 5px 残留）。 */
const onCtxOrderSchedule = () => {
  middleCollapsed.value = true
  rightCollapsed.value = false
  ElMessage.success('已切换：BOM 表已收起 / 右表最大化')
}

/* ---- 命令 3：隐藏未出货订单（折叠为侧栏窄条，与工具栏按钮同一套状态） ---- */
const onHideUnfinished = () => {
  unfinishedCollapsed.value = true
  ElMessage.success('已隐藏未出货订单')
}

/* ---- 命令 4：显示未出货订单（强制 700px，中间/右侧按比例同步收缩） ---- */
const onShowUnfinished = () => {
  const wrap = tablesWrapRef.value
  const oldLeft = leftWidth.value
  // 折叠态时最左侧只占 COLLAPSED_STRIP_W(5px) 窄条且无分隔条，据此推算当前右侧实际宽度
  const oldUnfinished = unfinishedCollapsed.value ? COLLAPSED_STRIP_W : unfinishedWidth.value
  const oldSplit = unfinishedCollapsed.value ? 6 : 12
  unfinishedWidth.value = 700
  unfinishedCollapsed.value = false
  if (!wrap) {
    ElMessage.success('已显示未出货订单（700px）')
    return
  }
  const W = wrap.clientWidth
  const oldRight = Math.max(0, W - oldUnfinished - oldLeft - oldSplit)
  const available = Math.max(0, W - 700 - 12)
  // 保留当前 中间BOM表 : 右侧排程表 的宽度比例，两者同步收窄以腾出 700px
  if (oldLeft + oldRight > 0) {
    leftWidth.value = Math.max(5, Math.round(available * oldLeft / (oldLeft + oldRight)))
  } else {
    leftWidth.value = Math.max(5, available - 50)
  }
  ElMessage.success('已显示未出货订单（700px）')
}

/**
 * 调 /querySfahuc，返回结果填入右侧明细表，并构建 订单号||订单序号 命中集合用于左侧高亮。
 * orderNo / orderSeq 不传时回退到单头表单值。
 */
const loadScheduled = async (orderNo, orderSeq, opts = {}) => {
  rightLoading.value = true
  try {
    const res = await querySfahucSchedule({
      sfahucent: '60',
      sfahucsite: form.site,
      sfahuc004: orderNo ?? selectedOrderNo.value,
      sfahuc005: orderSeq ?? selectedOrderSeq.value,
      ...(opts.extraCond || {})   // 2026-11-26 右表查询：品号/成本中心编号/名称等额外条件
    })
    const master = res.data?.master ?? res.data?.data?.master ?? []
    // 后端返回的是 datetime（2026-09-01 00:00:00），统一截取为日期型 YYYY-MM-DD，否则保存会出错
    const loaded = (Array.isArray(master) ? master : []).map((r) => {
      const row = {
        ...r,
        sfahuc006: toDateStr(r.sfahuc006),
        sfahuc007: toDateStr(r.sfahuc007),
        sfahuc022: toDateStr(r.sfahuc022),
        _woOptions: null,
        _woLoading: false
      }
      // 从库加载的行：存一份保存字段快照，供“仅提交有变化的行”比对
      row._origin = saveFieldsOf(row)
      return row
    })
    if (opts.append) {
      // 批量展开：多次加载按主键去重合并（后加载的库内行优先，避免重复行）
      const rowKey = (r) => `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`
      const merged = new Map()
      for (const r of scheduledList.value) merged.set(rowKey(r), r)
      for (const r of loaded) merged.set(rowKey(r), r)
      scheduledList.value = Array.from(merged.values())
    } else {
      scheduledList.value = loaded
    }
    // 替代原 el-table default-sort（分页后它只排当前页）：对全量按默认列「品号」升序
    scheduledList.value.sort((a, b) => String(a?.sfahuc002 ?? '').localeCompare(String(b?.sfahuc002 ?? ''), 'zh-CN', { numeric: true }))
    rightPage.value = 1 // 右表分页：新数据回到第 1 页
    const keys = new Set()
    for (const r of scheduledList.value) {
      keys.add(`${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`)
    }
    scheduledKeys.value = keys
    // 2026-11-28 双击提速：主表数据一到就先渲染右表（rightLoading 在 finally 里立即解除），
    // 补充列（已排数量/品名/成本中心名）改为后台异步补齐，不再阻塞右表展示。
    // 口径：仅 opts.lazyExtras=true（双击路径）生效；其余路径（保存后刷新/批量展开）仍 await，
    // 保证那些流程的后续步骤拿到的是补齐后的完整行数据。
    // 补齐过程逐行修改响应式属性，el-table 会自动更新对应单元格。
    if (opts.lazyExtras) {
      fillLoadedRowExtras().catch((e) => console.warn('[loadScheduled] 后台补齐列失败(不阻断):', e?.message))
    } else {
      await fillLoadedRowExtras()
    }
  } catch (err) {
    ElMessage.error('获取排程明细失败: ' + (err.response?.data?.message || err.message))
    scheduledList.value = []
    scheduledKeys.value = new Set()
    rightPage.value = 1
  } finally {
    rightLoading.value = false
  }
}

/** 2026-11-27 右表导出 Excel：导出当前右表（排程明细）为「排程明细数据」+「填写说明」两个 sheet */
const onExportRightExcel = async () => {
  try {
    const XLSX = await import('xlsx')
    const header = RIGHT_EXCEL_COLUMNS.map(c => c.label)
    const aoa = [header]
    for (const r of scheduledList.value) {
      aoa.push(RIGHT_EXCEL_COLUMNS.map(c => {
        const v = r[c.field]
        return v === undefined || v === null ? '' : String(v)
      }))
    }
    const ws = XLSX.utils.aoa_to_sheet(aoa)
    ws['!cols'] = RIGHT_EXCEL_COLUMNS.map(c => ({ wch: Math.max(10, Math.min(26, c.label.length * 2 + 6)) }))

    const guideRows = [
      ['列名', '是否可导入', '数据库字段', '填写说明'],
      ...RIGHT_EXCEL_COLUMNS.map(c => [c.label, c.importable === false ? '否' : '是', c.field, c.note]),
      [],
      ['填写规则', ''],
      ['1', '导入按「工单号+品号」匹配右表已有行并更新可导入列；找不到对应行时跳过，不会新增行。'],
      ['2', '日期统一 YYYY-MM-DD（如 2026-11-27）；排程数量只能是数字。'],
      ['3', '导入只更新右表数据，不会直接落库；请核对后点右表「保存」。'],
      ['4', '品名/成本中心名称/可排数量等为系统带出只读列，模板中不提供导入。'],
      ['5', '导出文件包含当前右表全部行；如需按条件导出，请先用右表查询过滤。']
    ]
    const gws = XLSX.utils.aoa_to_sheet(guideRows)
    gws['!cols'] = [{ wch: 24 }, { wch: 12 }, { wch: 18 }, { wch: 90 }]

    const wb = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(wb, ws, '排程明细数据')
    XLSX.utils.book_append_sheet(wb, gws, '填写说明')
    const d = new Date()
    const stamp = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    XLSX.writeFile(wb, `排程明细模板_${stamp}.xlsx`)
    ElMessage.success(`已导出排程明细（当前 ${scheduledList.value.length} 行）`)
  } catch (err) {
    ElMessage.error('导出 Excel 失败: ' + (err?.message || err))
  }
}

/**
 * 2026-11-27 导入右表 Excel：解析「排程明细数据」页，按「工单号+品号」匹配右表已有行，
 * 只更新可导入列（排程数量/开工/完工/需求日期/成本中心编号），找不到的行跳过。导入不直接落库。
 */
const onRightExcelFileChange = async (e) => {
  const file = e.target?.files?.[0]
  if (e.target) e.target.value = '' // 允许重复选择同一文件
  if (!file) return
  importingRightExcel.value = true
  try {
    const XLSX = await import('xlsx')
    const buf = await file.arrayBuffer()
    const wb = XLSX.read(buf, { type: 'array' })
    // 2026-11-28 防混用：这是右表导入入口，如果选的是主计划导出的文件直接提示，不再回退解析
    if (!wb.Sheets?.['排程明细数据']) {
      if (wb.Sheets?.['主计划数据']) {
        ElMessage.warning('这是「主计划排程档模板」导出的文件，请用主计划表工具栏的「导入EXCEL」导入；右表导入请使用右表导出的「排程明细模板」文件')
        return
      }
    }
    const ws = wb.Sheets?.['排程明细数据'] || wb.Sheets?.[wb.SheetNames?.[0]]
    if (!ws) { ElMessage.warning('Excel 中没有可读取的工作表'); return }
    const raw = XLSX.utils.sheet_to_json(ws, { defval: '', raw: false })
    if (!raw.length) { ElMessage.warning('未读取到数据行，请先导出模板并填写'); return }

    const pick = (r, names) => {
      for (const n of names) {
        if (r[n] !== undefined && String(r[n]).trim() !== '') return String(r[n]).trim()
      }
      return ''
    }
    const rows = []
    const errors = []
    // 2026-11-28 缺匹配键的无效行也收集原始行（含原因），随未匹配行一并导出 Excel
    const invalidItems = []
    raw.forEach((r, idx) => {
      const row = {}
      // 2026-11-28 修复：工单号/品号是匹配键，虽然标了 importable:false（不允许被 Excel 覆盖右表业务列），
      // 但必须先从 Excel 里解析出来用于匹配；原来整个循环跳过它们导致 row.sfahuc001/sfahuc002
      // 永远为 undefined，所有行都误报「缺匹配键(工单号/品号)」，右表导入从未成功过
      row.sfahuc001 = pick(r, ['工单号', 'sfahuc001'])
      row.sfahuc002 = pick(r, ['品号', 'sfahuc002'])
      for (const c of RIGHT_EXCEL_COLUMNS) {
        if (c.importable === false) continue
        const val = pick(r, [c.label, c.field])
        row[c.field] = RIGHT_DATE_FIELDS.includes(c.field) ? normalizePlanDate(val) : val
      }
      if (!row.sfahuc001 || !row.sfahuc002) {
        errors.push(`第 ${idx + 2} 行缺匹配键(工单号/品号)`)
        invalidItems.push({ raw: r, reason: '缺匹配键：工单号/品号为空' })
        return
      }
      row._raw = r // 2026-11-28 保留原始行（含只读列），未匹配导出 Excel 时用
      rows.push(row)
    })
    // 未匹配行导出（2026-11-28 用户要求：未匹配 + 缺匹配键两类都导出成 Excel 便于修正后重导）
    const exportProblemRows = (items) => {
      if (!items.length) return
      try {
        const header = ['原因', ...RIGHT_EXCEL_COLUMNS.map(c => c.label)]
        const aoa = [header, ...items.map(it =>
          [it.reason,
           ...RIGHT_EXCEL_COLUMNS.map(c => {
             const v = it.raw[c.label]
             return v === undefined || v === null ? '' : String(v)
           })]
        )]
        const ws = XLSX.utils.aoa_to_sheet(aoa)
        ws['!cols'] = [{ wch: 32 }, ...RIGHT_EXCEL_COLUMNS.map(c => ({ wch: Math.max(10, Math.min(26, c.label.length * 2 + 6)) }))]
        const wbOut = XLSX.utils.book_new()
        XLSX.utils.book_append_sheet(wbOut, ws, '未匹配行')
        const d = new Date()
        const stamp = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
        XLSX.writeFile(wbOut, `排程明细_未匹配行_${stamp}.xlsx`)
      } catch (expErr) {
        console.warn('[导入排程明细] 未匹配行导出 Excel 失败(不影响导入):', expErr?.message)
      }
    }
    if (errors.length) {
      ElMessage.warning(`有 ${errors.length} 行无效：${errors.slice(0, 3).join('；')}${errors.length > 3 ? ' …' : ''}`)
      if (!rows.length) {
        // 全部行都缺匹配键：没有可导入内容，但仍导出问题行供修正
        exportProblemRows(invalidItems)
        return
      }
    }

    // 匹配键：工单号 + 品号（与 /saveSfahuc 判重口径一致）
    const keyOf = r => `${String(r.sfahuc001 ?? '').trim()}||${String(r.sfahuc002 ?? '').trim()}`
    const index = new Map()
    scheduledList.value.forEach((r, i) => index.set(keyOf(r), i))
    let updated = 0, skipped = 0
    const skippedRaw = [] // 2026-11-28 未匹配到的原始行，导出 Excel 用
    for (const r of rows) {
      const i = index.get(keyOf(r))
      if (i === undefined) { skipped++; skippedRaw.push(r._raw ?? r); continue }
      const target = scheduledList.value[i]
      for (const c of RIGHT_EXCEL_COLUMNS) {
        if (c.importable === false) continue
        if (r[c.field] !== '') target[c.field] = r[c.field]
      }
      updated++
    }
    if (!updated && !skipped) ElMessage.warning('没有可更新的行')
    else if (skipped) {
      // 2026-11-28 用户要求：未匹配行 + 缺匹配键无效行一并导出 Excel，便于核对修正后重新导入
      exportProblemRows([
        ...invalidItems,
        ...skippedRaw.map(r => ({ raw: r, reason: '工单号+品号未匹配到右表已有行' }))
      ])
      ElMessage.info(`已更新 ${updated} 行；${skipped} 行未匹配到右表（工单号+品号不存在），已跳过${invalidItems.length ? `；另有 ${invalidItems.length} 行缺匹配键` : ''}，问题行已导出「排程明细_未匹配行」Excel`)
    }
    else ElMessage.success(`已更新 ${updated} 行；请核对后点右表「保存」落库`)
  } catch (err) {
    ElMessage.error('导入 Excel 失败: ' + (err?.response?.data?.message || err?.message || err))
  } finally {
    importingRightExcel.value = false
  }
}

/** 成本中心编码 -> 名称 映射（懒加载一次，/queryDept）；同时作为左表「生产部门」下拉选项 */
const deptNameMap = ref({})
const deptOptions = ref([])
let deptMapLoaded = false
const ensureDeptNameMap = async () => {
  if (deptMapLoaded) return
  try {
    // ooeg003='3' → 责任中心类型为成本中心（与车间计划排程一致）
    const res = await queryDept({ ooefl001: '', ooefl003: '', ooeg003: '3' })
    const list = res.data?.master ?? res.data?.data ?? []
    // 大小写不敏感取值（与车间计划排程一致）
    const get = (obj, ...keys) => {
      for (const k of keys) {
        const hit = Object.keys(obj || {}).find((x) => x.toLowerCase() === k.toLowerCase())
        if (hit && obj[hit] != null && obj[hit] !== '') return obj[hit]
      }
      return ''
    }
    const map = {}
    const options = []
    for (const item of list) {
      const code = String(get(item, 'ooefl001')).trim()
      const name = String(get(item, 'ooefl003')).trim()
      if (code) {
        map[code] = name
        options.push({ code, name })
      }
    }
    // 当前账号部门若不在下拉列表里（如部门类型不同），补一个选项，避免默认值显示成裸编码
    if (form.prodDept && !map[form.prodDept]) {
      try {
        const info = JSON.parse(localStorage.getItem('deptInfo') || '{}')
        options.unshift({ code: form.prodDept, name: info.deptName || form.prodDept })
      } catch (e) { /* ignore */ }
    }
    if (options.length) {
      deptNameMap.value = map
      deptOptions.value = options
      deptMapLoaded = true
    }
  } catch (e) {
    // 查询失败则名称留空，不影响主流程
  }
}

/** 查询回显的行补 可排数量 与 成本中心名称 */
const fillLoadedRowExtras = async () => {
  if (!scheduledList.value.length) return
  // 2026-11-28 提速：下面三步互不依赖（已排数量按订单键查、品名按品号查、部门映射是独立字典），
  // 原来串行 await 是三段网络往返相加，改为 Promise.all 并行，总耗时≈最慢一段
  await Promise.all([
    fillOrderSchedulableQty(),
    fillItemNames(),
    fillCostCenterNames()
  ])
}

/** 补 可排数量 = 订单需求量(sfahuc011) - 已排数量(ypgds，按 订单号+订单序号+品号 查) */
const fillOrderSchedulableQty = async () => {
  const rows = scheduledList.value
  if (!rows.length) return
  // 一次批量查询（原来逐订单行 N 次请求）；失败时降级为逐行查询
  const pairMap = new Map()
  for (const r of rows) {
    const no = String(r.sfahuc004 ?? '').trim()
    const seq = String(r.sfahuc005 ?? '').trim()
    if (no) pairMap.set(`${no}||${seq}`, { no, seq })
  }
  const pairs = [...pairMap.values()]
  if (!pairs.length) return
  let batchOk = false
  try {
    const res = await batchQueryOrderScheduledQty({
      sfahucent: form.enterpriseCode || '60',
      sfahucsite: form.site || 'NBYL',
      pairs
    })
    const list = res.data?.list ?? []
    const ypgdsMap = new Map()
    for (const it of list) {
      const k = `${it.sfahuc004 ?? ''}||${it.sfahuc005 ?? ''}||${it.sfahuc002 ?? ''}`
      ypgdsMap.set(k, toNumOrNull(it.ypgds) ?? 0)
    }
    for (const r of rows) {
      const k = `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`
      const ypgds = ypgdsMap.has(k) ? ypgdsMap.get(k) : 0
      r.orderSchedulableQty = calcOrderSchedulableQty(toNumOrNull(r.sfahuc011), ypgds)
    }
    batchOk = true
  } catch (e) {
    console.warn('[fillLoadedRowExtras] 批量已排数量查询失败，降级逐行查询:', e?.message)
  }
  if (batchOk) return
  // 降级：按 订单号+序号+品号 逐行查询（与旧逻辑一致）
  const keySet = new Set()
  for (const r of rows) {
    const k = `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`
    if (!keySet.has(k)) keySet.add(k)
  }
  const keys = [...keySet]
  const CONCURRENCY = 4
  for (let i = 0; i < keys.length; i += CONCURRENCY) {
    const batch = keys.slice(i, i + CONCURRENCY)
    await Promise.all(batch.map(async (k) => {
      const [oNo, oSeq, itemNo] = k.split('||')
      const qtyReq = {
        token: TOKEN,
        sfahucent: form.enterpriseCode || '60',
        sfahucsite: form.site || 'NBYL',
        sfahuc004: oNo,
        sfahuc005: oSeq,
        sfahuc002: itemNo
      }
      setReqJson('queryOrderScheduledQty', qtyReq)
      try {
        const res = await queryOrderScheduledQty(qtyReq)
        const ypgds = toNumOrNull(res.data?.ypgds) ?? 0
        for (const r of rows) {
          if ((r.sfahuc004 ?? '') === oNo && (r.sfahuc005 ?? '') === oSeq && (r.sfahuc002 ?? '') === itemNo) {
            r.orderSchedulableQty = calcOrderSchedulableQty(toNumOrNull(r.sfahuc011), ypgds)
          }
        }
      } catch (e) {
        // 查询失败留空，不阻断
      }
    }))
  }
}

/** 补 品名：先用缓存，剩余品号一次批量查 /batchSearchItemDesc（原来逐行 /searchItemDesc） */
const fillItemNames = async () => {
  const rows = scheduledList.value
  if (!rows.length) return
  const pendingRows = rows.filter((r) => !r.itemName)
  const missingItems = [...new Set(pendingRows
    .map((r) => String(r.sfahuc002 ?? '').trim())
    .filter(Boolean))]
  if (!missingItems.length) return
  let batchNameOk = false
  const toQuery = missingItems.filter((no) => itemNameCache.value[no] === undefined)
  if (toQuery.length === 0) {
    batchNameOk = true
  } else {
    try {
      const res = await batchSearchItemDesc({ items: toQuery })
      const list = res.data?.list ?? []
      const nameMap = {}
      for (const it of list) {
        const no = String(it.imaal001 ?? '').trim()
        if (no) nameMap[no] = it.imaal003 ?? ''
      }
      const cache = { ...itemNameCache.value }
      // 后端未返回的品号缓存为空，避免下次重复查询
      for (const no of toQuery) cache[no] = nameMap[no] ?? ''
      itemNameCache.value = cache
      batchNameOk = true
    } catch (e) {
      console.warn('[fillLoadedRowExtras] 批量品名查询失败，降级逐行查询:', e?.message)
    }
  }
  if (batchNameOk) {
    for (const r of pendingRows) {
      const no = String(r.sfahuc002 ?? '').trim()
      if (no && itemNameCache.value[no] !== undefined) r.itemName = itemNameCache.value[no]
    }
  } else {
    await Promise.all(pendingRows.map((r) => ensureItemName(r)))
  }
}

/** 补 成本中心名称（按 sfahuc008 从 /queryDept 映射补齐） */
const fillCostCenterNames = async () => {
  const rows = scheduledList.value
  if (!rows.length) return
  await ensureDeptNameMap()
  const map = deptNameMap.value
  for (const r of rows) {
    if (r.costCenterName) continue
    const code = String(r.sfahuc008 ?? '').trim()
    if (!code) continue
    // 先精确匹配，再退化为大小写不敏感匹配
    let name = map[code]
    if (!name) {
      const hit = Object.keys(map).find((k) => k.toLowerCase() === code.toLowerCase())
      name = hit ? map[hit] : ''
    }
    if (name) r.costCenterName = name
  }
}

/**
 * 查询未出货订单明细（最左侧明细表）：调 /queryUnfinishedOrders。
 * 仅发送单头中已填写的条件（订单号/订单序号/品号 来自单头已有字段；
 * 交货日期/订单日期上下限、品名、业务员 来自新增的单头条件），空值不传后端。
 */
const loadUnfinishedOrders = async () => {
  unfinishedLoading.value = true
  try {
    // 期初来源：调 /queryOpeningData（表 K：A=订单号 B=订单序号 C=品号 D=数量），键名已对齐
    if (orderSource.value === 'opening') {
      const openingBody = { token: TOKEN }
      if (form.customerOrderNo) openingBody.kdocno = form.customerOrderNo
      if (form.orderSeq) openingBody.kseq = form.orderSeq
      if (form.itemNo) openingBody.kitem = form.itemNo
      if (form.prodDept) openingBody.prodDept = form.prodDept   // 生产部门（左表表头条件）
      setReqJson('queryOpeningData', openingBody)
      const openingRes = await queryOpeningData(openingBody)
      const openingList = openingRes.data?.list ?? openingRes.data?.data?.list ?? []
      setUnfinishedList(openingList) // 统一入口：保留原始顺序 + 分页重置到第 1 页
      return
    }
    // 备单来源：调 /queryBackupOrders（psab_t/psaa_t），返回键名与订单来源对齐（后端已映射）
    if (orderSource.value === 'backup') {
      const backupBody = {
        token: TOKEN,
        psabent: form.enterpriseCode || '60',
        psabsite: form.site || 'NBYL'
      }
      if (form.customerOrderNo) backupBody.psabdocno = form.customerOrderNo   // 备单号
      if (form.orderSeq) backupBody.psabseq = form.orderSeq                   // 备单序号
      if (form.itemNo) backupBody.psab001 = form.itemNo                       // 品号
      if (form.deliveryDateStart) backupBody.psab003_start = form.deliveryDateStart // 订单交期起
      if (form.deliveryDateEnd) backupBody.psab003_end = form.deliveryDateEnd       // 订单交期止
      if (form.productName) backupBody.imaal003 = form.productName            // 品名
      if (form.prodDept) backupBody.prodDept = form.prodDept                   // 生产部门（左表表头条件）
      setReqJson('queryBackupOrders', backupBody)
      const backupRes = await queryBackupOrders(backupBody)
      const backupList = backupRes.data?.list ?? backupRes.data?.data?.list ?? []
      setUnfinishedList(backupList) // 统一入口：保留原始顺序 + 分页重置到第 1 页
      return
    }
    const body = {
      token: TOKEN,
      xmddent: form.enterpriseCode || '60',
      xmddsite: form.site || 'NBYL'
    }
    if (form.customerOrderNo) body.xmdddocno = form.customerOrderNo
    if (form.orderSeq) body.xmddseq = form.orderSeq
    if (form.itemNo) body.xmdd001 = form.itemNo
    if (form.deliveryDateStart) body.xmdd011_start = form.deliveryDateStart
    if (form.deliveryDateEnd) body.xmdd011_end = form.deliveryDateEnd
    if (form.orderDateStart) body.xmdadocdt_start = form.orderDateStart
    if (form.orderDateEnd) body.xmdadocdt_end = form.orderDateEnd
    if (form.productName) body.imaal003 = form.productName
    if (form.salesman) body.ooag011 = form.salesman
    if (form.replenishStrategy?.length) body.imaf013 = form.replenishStrategy.join(',')
    if (form.prodDept) body.prodDept = form.prodDept   // 生产部门（左表表头条件）
    setReqJson('queryUnfinishedOrders', body)
    const res = await queryUnfinishedOrders(body)
    const list = res.data?.list ?? res.data?.data?.list ?? []
    setUnfinishedList(list) // 统一入口：保留原始顺序 + 分页重置到第 1 页
  } catch (err) {
    ElMessage.error('获取未出货订单失败: ' + (err.response?.data?.message || err.message))
    setUnfinishedList([])
  } finally {
    unfinishedLoading.value = false
  }
}

/**
 * 查询按钮：仅刷新最左侧未出货订单明细表（/queryUnfinishedOrders）。
 * 中间 BOM 树表与右侧排程明细不再由查询按钮直接获取，
 * 而是由点击最左侧未出货订单行触发（onUnfinishedRowClick）。
 */
const loadBomTree = async () => {
  await loadUnfinishedOrders()
  // 清空中间/右侧与当前选中订单，等待用户选择具体订单行
  bomTree.value = []
  scheduledList.value = []
  scheduledKeys.value = new Set()
  selectedOrderNo.value = ''
  selectedOrderSeq.value = ''
}

/**
 * 点击最左侧未出货订单明细行：用该行的 订单号(xmdddocno) + 订单序号(xmddseq)
 * 调 /queryOrderBom，结果填入中间 BOM 树表；同时按该订单号+订单序号 载入右侧已排程明细。
 */
const onUnfinishedRowClick = async (row) => {
  if (!row) return
  const orderNo = row.xmdddocno || ''
  const orderSeq = row.xmddseq || ''
  if (!orderNo) {
    ElMessage.warning('该行缺少订单号，无法查询 BOM')
    return
  }
  // 记录当前选中的订单（仅用于查询与保存后回查，不回填到单头 订单号/订单序号）
  selectedOrderNo.value = orderNo
  selectedOrderSeq.value = orderSeq
  await loadBomAndSchedule(orderNo, orderSeq, row.xmdd001 ?? '')
}

/**
 * 按 订单号(xmdddocno) + 订单序号(xmddseq) 调 /queryOrderBom 载入中间 BOM 树，
 * 再为每行按品号查 /queryItemBasicInfo 补 UPPH，并同步右侧已排程明细。
 * 备单来源（orderSource='backup'）时改传 psabdocno/psabseq/psab001，
 * 后端按备单中的品号从 psab_t 取根节点展开 BOM，工单关联 sfaa022=备单号。
 */
const loadBomAndSchedule = async (orderNo, orderSeq, itemNo = '', opts = {}) => {
  if (!opts.skipLoading) treeLoading.value = true
  try {
    const bomReq = {
      xmdddocno: orderNo,
      xmddseq: orderSeq,
      imaf013: '2', // 主计划排程：只返回自制件（显式传入，保持原行为）
      x_flag: form.hidePhantom ? 'N' : ''
    }
    if (orderSource.value === 'backup') {
      // 备单来源：根节点改从 psab_t 取，按备单中的品号展开（不传 xmdd* 条件）
      bomReq.xmdddocno = ''
      bomReq.xmddseq = ''
      bomReq.psabdocno = orderNo
      bomReq.psabseq = orderSeq
      if (itemNo) bomReq.psab001 = itemNo
    } else if (orderSource.value === 'opening') {
      // 期初来源：根节点从表 K 取，按 C 品号展开（A/B 当作订单号/序号）
      bomReq.xmdddocno = ''
      bomReq.xmddseq = ''
      bomReq.kdocno = orderNo
      bomReq.kseq = orderSeq
      if (itemNo) bomReq.kitem = itemNo
    }
    const res = await fetchBomTree(bomReq)
    const rawTree = res.data?.tree ?? res.data?.data?.tree ?? []
    // 注意：不再复位 treeSeq —— 若复位会让新数据的 row-key(tree-N) 与上次相同，
    // Vue 复用旧 <tr>，el-table 按下标手工添加的 hover-row 灰底残留无法清除（表现为多行发灰）
    currentBomItemNo.value = '' // 重新载入 BOM 后清空选中品号，右表高亮随之取消
    const newNodes = addTreeIds(Array.isArray(rawTree) ? rawTree : [])
    // 批量展开：多次调用的树累加，而不是覆盖
    bomTree.value = opts.append ? bomTree.value.concat(newNodes) : newNodes
    if (!opts.append && bomTree.value.length === 0) {
      ElMessage.info('未查询到 BOM 结构数据')
    }
    // UPPH：按节点品号（level=1 取 bmba001，其余取 bmba003）查 queryItemBasicInfo，
    // 结果直接回填到节点对象的 upph 字段
    const allNodes = flattenTree(bomTree.value)
    for (const n of allNodes) {
      n.itemNo = n.level === 1 ? (n.bmba001 || '') : (n.bmba003 || '')
      // 成本中心 / 成本中心名为空时，用默认成本中心（imae035 / imae035Name）填补
      if (!n.sfaa068 && n.imae035) n.sfaa068 = n.imae035
      if (!n.ooefl003 && n.imae035Name) n.ooefl003 = n.imae035Name
    }
    await fillUpph(allNodes)
    // BOM 查询之后，按当前订单号 + 订单序号 查已排程明细，填入右侧表
    // 批量展开时由 batchExpand 统一处理右表，避免每次调用覆盖已加载行
    if (!opts.skipRightLoad) await loadScheduled(orderNo, orderSeq)
  } catch (err) {
    if (!opts.silent) ElMessage.error('获取 BOM 结构失败: ' + (err.response?.data?.message || err.message))
    else throw err
  } finally {
    if (!opts.skipLoading) treeLoading.value = false
  }
}

/**
 * 期初数据 Excel 导入：前端解析后调用 /importOpeningData 批量写入表 K (A,B,C,D)。
 * 表头支持中文名或 A/B/C/D 列名：订单号(A)、订单序号(B)、品号(C)、数量(D)。
 */
const onOpeningFileChange = async (e) => {
  const file = e.target?.files?.[0]
  if (e.target) e.target.value = '' // 允许重复选择同一文件
  if (!file) return
  importingOpening.value = true
  try {
    const XLSX = await import('xlsx')
    const buf = await file.arrayBuffer()
    const wb = XLSX.read(buf, { type: 'array' })
    const ws = wb.Sheets?.[wb.SheetNames?.[0]]
    if (!ws) { ElMessage.warning('Excel 中没有可读取的工作表'); return }
    const raw = XLSX.utils.sheet_to_json(ws, { defval: '', raw: false })
    const pick = (r, keys) => {
      for (const k of keys) {
        if (r[k] !== undefined && String(r[k]).trim() !== '') return String(r[k]).trim()
      }
      return ''
    }
    const rows = raw.map(r => ({
      orderNo: pick(r, ['订单号', 'A', '单号']),
      orderSeq: pick(r, ['订单序号', '序号', 'B']),
      itemNo: pick(r, ['品号', '件料编号', 'C']),
      qty: pick(r, ['数量', 'D']).replace(/,/g, '')
    })).filter(r => r.orderNo && r.itemNo && r.qty)
    if (!rows.length) {
      ElMessage.warning('未读取到有效数据行（需包含 订单号/品号/数量）')
      return
    }
    const res = await importOpeningData(rows)
    const data = res.data ?? {}
    if (data.success === false) {
      ElMessage.error('导入期初数据失败: ' + (data.message || '未知错误'))
      return
    }
    ElMessage.success(`已导入期初数据 ${data.inserted ?? rows.length} 行${data.skipped ? `，跳过 ${data.skipped} 行` : ''}`)
    await loadUnfinishedOrders()
  } catch (err) {
    ElMessage.error('导入期初数据失败: ' + (err.response?.data?.message || err.message))
  } finally {
    importingOpening.value = false
  }
}

// ============ 主计划排程档（sfamuc_t）业务逻辑 ============
/** 加载主计划档：POST /querySfagucMain，按传入条件过滤（不传则可能查全部，故调用方一律传 buildPlanQueryCond()）；
 *  已保存行主键只读（_saved=true）。 */
const loadPlanList = async (cond = {}) => {
  planLoading.value = true
  const __t0 = performance.now()
  try {
    const res = await querySfagucMain(form.enterpriseCode || '60', form.site || 'NBYL', cond)
    const list = res.data?.list ?? res.data?.data?.list ?? []
    const __t = Math.round(performance.now() - __t0)
    const __bt = res.data?.timing
    console.log(`[querySfagucMain] 前端 ${__t}ms / 后端 ${__bt ? JSON.stringify(__bt) : '无timing'} / ${list.length} 行`)
    // 2026-11-25：查询/保存后重查一律标记 _saved=true，并退出编辑模式（整表只读）
    // 2026-11-27：主表序号(sfamucseq)为空时默认等于行号，查询回显即补齐，保存时也会落库
    planList.value = (Array.isArray(list) ? list : []).map((r, i) => ({
      ...r,
      sfagucseq: String(r.sfagucseq ?? '').trim() || String(i + 1),
      _saved: true
    }))
    planEditable.value = false
    planSelectedRows.value = []
    planTableRef.value?.clearSelection?.()
    planPage.value = 1
  } catch (err) {
    ElMessage.error('获取主计划排程档失败: ' + (err.response?.data?.message || err.message))
    planList.value = []
    planEditable.value = false
    planSelectedRows.value = []
  } finally {
    planLoading.value = false
  }
}

/** 2026-11-27 统一组装主计划查询条件：页面首次加载、点查询、保存后刷新、退出编辑都走这里。
 *  默认条件来自 planQuery（排程日期今天~+7天），边界值统一 TRIM；用户清空日期区间时才退化为不限日期。 */
const buildPlanQueryCond = () => {
  const range = Array.isArray(planQuery.planDateRange) ? planQuery.planDateRange : []
  return {
    docNo: String(planQuery.docNo ?? '').trim(),
    itemNo: String(planQuery.itemNo ?? '').trim(),
    planDateStart: range[0] || '',
    planDateEnd: range[1] || '',
    costCenter: String(planQuery.costCenter ?? '').trim(),
    prodDept: String(planQuery.prodDept ?? '').trim()
  }
}

/** 主计划表「查询」按钮：按订单号/品号/排程日期/成本中心/生产部门查 sfamuc_t */
const onQueryPlan = () => {
  // 2026-12-01 allow-create 下拉里键入但未按 Enter 的文本不会写入 v-model，点「查询」时从输入框取回
  const input = document.querySelector('.plan-doc-select input')
  const typed = String(input?.value ?? '').trim()
  if (typed && typed !== String(planQuery.docNo ?? '').trim()) planQuery.docNo = typed
  loadPlanList(buildPlanQueryCond())
}

/** 2026-11-27 加载主计划查询下拉：成本中心(ooeg003='3')从 ooeg_t 全量；
 *  2026-11-28 生产部门按「计划员成本中心维护(oolfuc_t)」当前登录账号的配置行限定。
 *  匹配规则：先按登录账号(=ooag001)精确匹配；没有配置行时按登录账号的员工姓名(deptInfo.userName, ooag011)
 *  匹配同名员工的配置行；都没有则空下拉。
 *  tiptop 例外（用户 2026-11-28 口径）：内置超级账号，ooag_t 无此档案、无法在维护页配置，
 *  生产部门下拉显示全量部门（与主计划行级权限 tiptop 可编辑全部行的特权口径一致）。 */
const loadPlanQueryOptions = async () => {
  try {
    // 2026-11-27 用户口径修正：成本中心从 ooeg_t+ooefl_t 查，编号=ooeg001，显示=ooefl003(部门名称)
    const curAccount = String(localStorage.getItem('userAccount') || '').trim()
    // 2026-12-09 权限部门 all 与 tiptop 一样看全量部门下拉
    const isSuper = curAccount.toLowerCase() === 'tiptop' || hasAllDeptPermission(MODULE.MAIN_SCHEDULE)
    let curUserName = ''
    try { curUserName = String(JSON.parse(localStorage.getItem('deptInfo') || '{}')?.userName || '').trim() } catch (e) { /* ignore */ }
    const [ccRes, deptAllRes, oolfucRes] = await Promise.all([
      queryPlanDeptOptions({ ent: form.enterpriseCode || '60', site: form.site || 'NBYL', ooeg003: '3' }),
      queryPlanDeptOptions({ ent: form.enterpriseCode || '60', site: form.site || 'NBYL' }),
      // 按当前账号精确过滤 oolfuc_t（未登录到账号时后端不拼账号条件，回退全量）
      queryOolfuc({ ent: form.enterpriseCode || '60', site: form.site || 'NBYL', account: curAccount })
    ])
    const toOptions = (res) => {
      const list = res?.data?.data ?? res?.data ?? []
      return (Array.isArray(list) ? list : [])
        .map(o => ({ value: o.deptNo ?? '', label: `${o.deptNo ?? ''} ${o.deptFullName ?? ''}`.trim() }))
        .filter(o => o.value)
    }
    planCostCenterOptions.value = toOptions(ccRes)
    // 生产部门下拉：tiptop 超级账号=全量部门；普通账号=oolfuc_t 配置（按编码去重）
    let deptOpts = []
    if (isSuper) {
      deptOpts = toOptions(deptAllRes)
    } else {
      let oolfucRows = (oolfucRes?.data?.list ?? [])
      if (!oolfucRows.length && curUserName) {
        // 登录账号没有配置行：按员工姓名匹配同名员工的配置行（登录名与员工档案编号不一致的场景）
        try {
          const byNameRes = await queryOolfuc({ ent: form.enterpriseCode || '60', site: form.site || 'NBYL', keyword: curUserName })
          oolfucRows = (byNameRes?.data?.list ?? []).filter(
            (r) => String(r.staffName ?? '').trim().toLowerCase() === curUserName.toLowerCase()
          )
        } catch (e) { /* 按姓名兜底失败则按空配置处理 */ }
      }
      const seen = new Set()
      for (const r of oolfucRows) {
        const code = String(r.costCenter ?? '').trim()
        const name = String(r.costCenterName ?? '').trim()
        if (!code || seen.has(code)) continue
        seen.add(code)
        deptOpts.push({ value: code, label: `${code} ${name}`.trim() })
      }
    }
    planProdDeptOptions.value = deptOpts
    // 2026-11-28 用户口径：未在「计划员成本中心维护」配置的账号 → 下拉直接为空（不兜底补本部门）；
    // 默认值(当前账号部门)不在配置清单里时也清空，避免 el-select 显示裸编码且过滤出配置范围外的数据
    const deptNo = String(planQuery.prodDept ?? '').trim()
    if (deptNo && !deptOpts.some(o => o.value === deptNo)) {
      planQuery.prodDept = ''
    }
  } catch (e) {
    // 下拉加载失败不阻断查询，用户仍可手工输入编号
    console.warn('[主计划] 成本中心/生产部门下拉加载失败', e)
  }
}

/** 从左侧未交订单表勾选行 → 加入主计划档（sfamuc_t，2026-11-25 换表后）。
 *  口径（用户 2026-11-25 确认）：002=订单号 / 005=序号 / 006=品号 / 011=交期 从订单带出，
 *  003=未交量(undqty)，007 留空；008/009/010/004 由关联工单回填（见下方）。
 *  2026-11-25 追加：获取后按 sfaa022=订单号 + sfaa023=序号 + sfaa010=品号 关联 sfaa_t 工单，
 *    多工单号空格拼接、开工=最早 sfaa019、完工=最晚 sfaa020、供给数量=SUM(sfaa012 生产数量)。
 *  按 5 列主键去重，已存在的行不重复加入。 */
const onAddSelectedOrdersToPlan = async () => {
  const rows = unfinishedList.value.filter(r => unfinishedCheckedIds.value.has(unfinishedRowKey(r)))
  if (!rows.length) {
    ElMessage.warning('请先在左侧未交订单表勾选要加入主计划的订单')
    return
  }
  const exists = new Set(planList.value.map(r => `${r.sfaguc002 ?? ''}||${r.sfaguc005 ?? ''}||${r.sfaguc006 ?? ''}`))
  const addedRows = []
  let skipped = 0
  let planSeq = nextPlanSeq() // 2026-11-27：新增行序号从当前最大值+1 开始，首列可手改
  for (const r of rows) {
    const key = `${r.xmdddocno ?? ''}||${r.xmddseq ?? ''}||${r.xmdd001 ?? ''}`
    if (exists.has(key)) { skipped++; continue }
    exists.add(key)
    const row = {
      sfagucseq: String(planSeq++),
      sfaguc002: r.xmdddocno ?? '',
      sfaguc003: r.undqty ?? (Number(r.xmdd006 ?? 0) - Number(r.xmdd014 ?? 0)) ?? '',
      sfaguc004: '0',
      sfaguc005: r.xmddseq ?? '',
      sfaguc006: r.xmdd001 ?? '',
      sfaguc007: '',
      sfaguc008: '',
      sfaguc009: '',
      sfaguc010: '',
      sfaguc011: r.xmdd011 ? String(r.xmdd011).slice(0, 10) : '',
      ...planDefaults(),
      // 品名从左表订单行(imaal003)直接带出；规格左表没有，保存后重查会从 imaal_t 带出
      itemName: r.imaal003 || '',
      itemSpec: '',
      // 2026-11-27 业务员/客户随行带出（只显示不落库）：与左表同一行数据的 ooag011 / pmaal004
      ooag011: r.ooag011 || '',
      customerName: r.pmaal004 || '',
      _saved: false
    }
    addedRows.push(row)
    planList.value.push(row)
  }
  if (!addedRows.length) {
    ElMessage.warning(`勾选行均已存在于主计划档（跳过 ${skipped} 行）`)
    return
  }
  // 2026-11-28 从订单获取后立即重过滤左表：已排订单（订单号+序号）不再显示
  setUnfinishedList(unfinishedRawList.value)
  // 批量关联工单：一次请求回填所有新增行的工单号/日期/供给数量，避免逐行查库
  try {
    const res = await linkWorkOrdersForPlan(
      addedRows.map(r => ({ docNo: r.sfaguc002, docSeq: r.sfaguc005, itemNo: r.sfaguc006 })),
      form.enterpriseCode || '60', form.site || 'NBYL'
    )
    const links = res.data?.list ?? res.data?.data?.list ?? []
    const linkMap = new Map(links.map(l => [`${l.docNo ?? ''}||${l.docSeq ?? ''}||${l.itemNo ?? ''}`, l]))
    for (const row of addedRows) {
      const l = linkMap.get(`${row.sfaguc002}||${row.sfaguc005}||${row.sfaguc006}`)
      if (!l) continue
      row.sfaguc008 = l.workOrders || ''   // 工单号（多张空格分隔）
      row.sfaguc009 = l.startDate || ''    // 开工日期 = 最早预计开工日
      row.sfaguc010 = l.endDate || ''      // 完工日期 = 最晚预计完工日
      row.sfaguc004 = l.supplyQty ?? '0'   // 供给数量 = SUM(sfaa012)
      if (l.pph) row.sfaguc007 = l.pph     // 2026-11-27 主计划 UPPH = ROUND(3600/ecbaua050)，来自 ecba_t(ecba001=品号, ecba002='01')
      // 2026-11-26 成本中心编号默认取工单成本中心 sfaa068；线体下拉后续按其联动
      if (!row.sfaguc016 && l.costCenter) row.sfaguc016 = l.costCenter
    }
  } catch (err) {
    ElMessage.warning('工单关联失败，工单号/日期/供给数量请手工填写: ' + (err.response?.data?.message || err.message))
  }
  planPage.value = Math.max(1, Math.ceil(planList.value.length / planPageSize))
  ElMessage.success(`已加入 ${addedRows.length} 行到主计划档${skipped ? `，跳过 ${skipped} 行重复` : ''}`)
}

/** 主计划档新增空行（主键列可编辑，保存前必填） */
const onAddPlanRow = () => {
  planList.value.push({
    sfagucseq: nextPlanSeq(), // 2026-11-27 首列序号默认递增，可在编辑模式手改
    sfaguc002: '', sfaguc003: '', sfaguc004: '0', sfaguc005: '',
    sfaguc006: '', sfaguc007: '', sfaguc008: '', sfaguc009: '', sfaguc010: '', sfaguc011: '',
    ...planDefaults(),
    _saved: false
  })
  planPage.value = Math.max(1, Math.ceil(planList.value.length / planPageSize))
}

/**
 * 导出主计划 Excel 模板（2026-11-26）。
 * 数据页导出当前主计划数据（表头由 PLAN_EXCEL_COLUMNS 驱动），说明页写清主键/日期/同步口径；
 * 用户改完导入时按 订单号+序号+品号 覆盖已有行，新主键追加。
 */
const onExportPlanExcel = async () => {
  try {
    const XLSX = await import('xlsx')
    const header = PLAN_EXCEL_COLUMNS.map(c => c.label)
    const aoa = [header]
    for (const r of planList.value) {
      aoa.push(PLAN_EXCEL_COLUMNS.map(c => {
        const v = r[c.field]
        return v === undefined || v === null ? '' : String(v)
      }))
    }
    const ws = XLSX.utils.aoa_to_sheet(aoa)
    ws['!cols'] = PLAN_EXCEL_COLUMNS.map(c => ({ wch: Math.max(10, Math.min(26, c.label.length * 2 + 6)) }))

    const guideRows = [
      ['列名', '是否必填', '数据库字段', '填写说明'],
      ...PLAN_EXCEL_COLUMNS.map(c => [c.label, c.required ? '必填' : '选填', c.field, c.note]),
      [],
      ['填写规则', ''],
      // 2026-12-03：补充「工单号+序号留空自动匹配」口径，避免用户误以为序号仍必须手填
      ['1', '订单号+序号+品号为主键；序号与工单号同时留空时，按订单号+品号从 sfaa_t 自动带出 sfaa023/sfaadocno，多工单按序号拆行。'],
      ['2', '日期统一 YYYY-MM-DD（如 2026-11-26）；数值列只能是数字。'],
      ['3', '工单号多张用空格分隔；同序号多工单受主键限制会合并为一行并累加数量；开工/完工日期变更保存后同步 sfaa_t.sfaa019/020。'],
      ['4', '非主键列留空则保留表格中已有行的原值；新行留空则为空。'],
      ['5', '导入只写入表格，不会直接落库；请核对后点「保存主计划」。导入需先点「编辑」进入编辑模式。'],
      ['6', '品名/规格/姓名/阶数为系统带出只读列，模板中不提供，导入不会修改。'],
      ['7', '2026-11-26 新增：成本中心编号默认取工单成本中心(sfaa068)，线体按其联动；人数配置为产线按排人数。'],
      ['8', '2026-12-03 新增：自动匹配行的需求总数/供给总数取工单生产数量 sfaa012；sfaa010 是品号，不能当数量。']
    ]
    const gws = XLSX.utils.aoa_to_sheet(guideRows)
    gws['!cols'] = [{ wch: 24 }, { wch: 12 }, { wch: 18 }, { wch: 90 }]

    const wb = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(wb, ws, '主计划数据')
    XLSX.utils.book_append_sheet(wb, gws, '填写说明')
    const d = new Date()
    const stamp = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    XLSX.writeFile(wb, `主计划排程档模板_${stamp}.xlsx`)
    ElMessage.success(`已导出主计划模板（当前 ${planList.value.length} 行）`)
  } catch (err) {
    ElMessage.error('导出 Excel 模板失败: ' + (err?.message || err))
  }
}

/**
 * 导入主计划 Excel（2026-11-26）：解析「主计划数据」页，表头支持中文名或字段名，
 * 主键缺失的行跳过并提示。导入只合并到表格（同主键覆盖非空字段、新主键追加），不直接落库。
 */
const onPlanExcelFileChange = async (e) => {
  const file = e.target?.files?.[0]
  if (e.target) e.target.value = '' // 允许重复选择同一文件
  if (!file) return
  if (!planEditable.value) {
    ElMessage.warning('请先点「编辑」进入编辑模式再导入')
    return
  }
  importingPlanExcel.value = true
  try {
    const XLSX = await import('xlsx')
    const buf = await file.arrayBuffer()
    const wb = XLSX.read(buf, { type: 'array' })
    // 2026-11-28 防混用：这是主计划导入入口，如果选的是右表导出的文件直接提示；
    // 否则右表表头(订单序号/工单号等)映射不到主键列，会出现整表「缺主键(订单号/序号/品号)」的误导性报错
    if (!wb.Sheets?.['主计划数据']) {
      if (wb.Sheets?.['排程明细数据']) {
        ElMessage.warning('这是右表「排程明细模板」导出的文件，请用右表工具栏的「导入EXCEL」导入；主计划导入请使用主计划表导出的「主计划排程档模板」文件')
        return
      }
    }
    const ws = wb.Sheets?.['主计划数据'] || wb.Sheets?.[wb.SheetNames?.[0]]
    if (!ws) { ElMessage.warning('Excel 中没有可读取的工作表'); return }
    const raw = XLSX.utils.sheet_to_json(ws, { defval: '', raw: false })
    if (!raw.length) { ElMessage.warning('未读取到数据行，请先导出模板并填写'); return }

    // 2026-12-03：ERP 导出的排程表常用「来源单号/项次/+订单序号/生产数量」等表头，
    // 与主计划模板的「订单号/序号/需求总数」不同；先识别表头风格，再按别名取值，
    // 否则会误报「缺主键(订单号/品号)」。坑点：外部表的「序号」是行序号，主计划模板的「序号」才是订单序号。
    const normalizeHeader = (h) => String(h ?? '').replace(/^\+\s*/, '').trim()
    const headerMap = new Map(Object.keys(raw[0] || {}).map(k => [normalizeHeader(k), k]))
    const externalStyle = [...headerMap.keys()].some(h => h === '来源单号' || h === '生产数量')
    const pick = (r, names) => {
      for (const n of names) {
        const key = headerMap.get(normalizeHeader(n))
        if (key !== undefined && String(r[key] ?? '').trim() !== '') return String(r[key]).trim()
      }
      return ''
    }
    const ALIASES = {
      sfagucseq: externalStyle ? ['序号'] : [],
      sfaguc002: ['来源单号', '来源订单号'],
      // 外部表的订单序号优先取「+订单序号/项次」，绝不取「序号」（那是行序号）
      sfaguc005: externalStyle ? ['+订单序号', '订单序号', '项次', '来源序号', '来源项次'] : ['来源序号', '项次'],
      sfaguc006: ['生产品号', '料号'],
      sfaguc003: ['需求数量', '生产数量', '预排数量'],
      sfaguc004: ['供给数量', '生产数量', '预排数量'],
      sfaguc008: ['工单单号'],
      sfaguc009: ['预计开工', '预计开工日期'],
      sfaguc010: ['预计完工', '预计完工日期'],
      sfaguc011: ['交货日期', '订单交期'],
      sfaguc016: ['成本中心编码', '+成本中心编码'],
      sfaguc015: ['产线', '产线名称'],
      sfaguc017: ['按排人数', '人数'],
      sfaguc007: ['UPH', 'UPH值']
    }
    const namesFor = (c) => {
      const names = []
      if (!(externalStyle && c.field === 'sfaguc005')) names.push(c.label)
      names.push(c.field, ...(ALIASES[c.field] || []))
      return names
    }
    const parsed = []
    const errors = []
    const warnings = []
    raw.forEach((r, idx) => {
      const row = {}
      for (const c of PLAN_EXCEL_COLUMNS) {
        const val = pick(r, namesFor(c))
        row[c.field] = PLAN_DATE_FIELDS.includes(c.field) ? normalizePlanDate(val) : val
      }
      row._saved = false
      parsed.push({ row, sourceRow: idx + 2 })
    })

    // 2026-12-03：订单序号留空的行（含工单号已填、ERP 导出只有「来源单号」的场景），
    // 先按 sfaa022(订单号)+sfaa010(品号) 批量查 sfaa_t，用 sfaa023 回填订单序号；
    // 工单号也留空时再用 sfaadocno 回填，数量取 sfaa012。
    // 坑点：原 /linkWorkOrdersForPlan 必须有 sfaa023，无法处理「序号留空」，所以单独走这个入口。
    const expandKeys = []
    const seenExpandKey = new Set()
    for (const p of parsed) {
      const r = p.row
      if (r.sfaguc002 && r.sfaguc006 && !r.sfaguc005) {
        const k = `${r.sfaguc002}||${r.sfaguc006}`
        if (!seenExpandKey.has(k)) {
          seenExpandKey.add(k)
          expandKeys.push({ docNo: r.sfaguc002, itemNo: r.sfaguc006 })
        }
      }
    }
    const matchesByKey = new Map()
    if (expandKeys.length) {
      try {
        const res = await matchWorkOrdersForPlanImport(expandKeys, form.enterpriseCode || '60', form.site || 'NBYL')
        const matches = res.data?.list ?? res.data?.data?.list ?? []
        for (const m of matches) {
          const k = `${m.docNo ?? ''}||${m.itemNo ?? ''}`
          if (!matchesByKey.has(k)) matchesByKey.set(k, [])
          matchesByKey.get(k).push(m)
        }
      } catch (err) {
        errors.push(`自动匹配工单失败：${err.response?.data?.message || err.message}`)
      }
    }

    const rows = []
    let expanded = 0
    for (const p of parsed) {
      const r = p.row
      const source = p.sourceRow
      if (!r.sfaguc002 || !r.sfaguc006) {
        errors.push(`第 ${source} 行缺主键(订单号/品号)`)
        continue
      }
      // 订单序号留空：按 sfaa023 拆行；Excel 已填工单号时只取该工单的 sfaa023，避免串到同订单别张工单
      if (!r.sfaguc005) {
        let matches = matchesByKey.get(`${r.sfaguc002}||${r.sfaguc006}`) || []
        if (r.sfaguc008) {
          const wanted = new Set(String(r.sfaguc008).trim().split(/\s+/).map(s => s.toUpperCase()).filter(Boolean))
          matches = matches.filter(m => wanted.has(String(m.workOrder ?? '').trim().toUpperCase()))
          if (!matches.length) {
            errors.push(`第 ${source} 行工单号[${r.sfaguc008}]在 sfaa_t 中未找到对应订单序号`)
            continue
          }
        }
        const bySeq = new Map()
        for (const m of matches) {
          const seq = String(m.docSeq ?? '').trim()
          if (!seq) continue
          if (!bySeq.has(seq)) bySeq.set(seq, [])
          bySeq.get(seq).push(m)
        }
        if (!bySeq.size) {
          errors.push(`第 ${source} 行按订单号+品号未匹配到工单，请补订单序号/工单号`)
          continue
        }
        let first = true
        for (const [seq, group] of bySeq) {
          const target = first ? r : { ...r, sfagucseq: '' }
          first = false
          target.sfaguc005 = seq
          // Excel 已填工单号时保留原值；两列都空才用匹配到的工单号回填
          if (!r.sfaguc008) target.sfaguc008 = group.map(m => String(m.workOrder ?? '').trim()).filter(Boolean).join(' ')
          // 口径：sfaa010 是品号，需求/供给数量取 sfaa012 工单生产数量；同序号多工单累加，避免主键冲突
          const qty = group.reduce((sum, m) => {
            const n = Number(m.qty ?? 0)
            return sum + (Number.isFinite(n) ? n : 0)
          }, 0)
          const qtyText = String(qty)
          target.sfaguc003 = qtyText
          target.sfaguc004 = qtyText
          target._saved = false
          rows.push(target)
          expanded++
        }
        const merged = [...bySeq.values()].filter(g => g.length > 1).length
        if (merged) warnings.push(`第 ${source} 行有 ${merged} 组同序号多工单，已合并为一行并累加数量`)
        continue
      }
      if (!r.sfaguc005) {
        errors.push(`第 ${source} 行缺主键(序号)，请填订单序号或同时留空工单号自动匹配`)
        continue
      }
      rows.push(r)
    }
    if (warnings.length) ElMessage.warning(`自动匹配提示：${warnings.slice(0, 3).join('；')}${warnings.length > 3 ? ' …' : ''}`)
    if (errors.length) {
      ElMessage.warning(`有 ${errors.length} 行无效：${errors.slice(0, 3).join('；')}${errors.length > 3 ? ' …' : ''}`)
      if (!rows.length) return
    }

    // 按主键合并：同主键覆盖已有行的非空业务字段（留空保留原值），新主键追加为待保存新行
    const keyOf = r => `${r.sfaguc002 ?? ''}||${r.sfaguc005 ?? ''}||${r.sfaguc006 ?? ''}`
    const index = new Map()
    planList.value.forEach((r, i) => index.set(keyOf(r), i))
    let overwritten = 0, added = 0
    let excelSeq = nextPlanSeq() // 2026-11-27：Excel 未填「行序号」时按当前最大值+1 补齐
    const targetRows = [] // 2026-11-26：实际被导入/覆盖的行对象，供下面自动补交期和供给数量
    for (const r of rows) {
      const k = keyOf(r)
      if (index.has(k)) {
        const exist = planList.value[index.get(k)]
        for (const c of PLAN_EXCEL_COLUMNS) {
          if (r[c.field] !== '') exist[c.field] = r[c.field]
        }
        exist._saved = false
        targetRows.push(exist)
        overwritten++
      } else {
        // 2026-11-26：Excel 未填计划员/计划日期时沿用页面默认（当前账号、今天），与手工新增行口径一致
        const def = planDefaults()
        const newRow = { ...r }
        if (!newRow.sfaguc012) newRow.sfaguc012 = def.sfaguc012
        if (!newRow.sfaguc013) newRow.sfaguc013 = def.sfaguc013
        if (!newRow.planUserName) newRow.planUserName = def.planUserName
        if (!newRow.sfagucseq) newRow.sfagucseq = String(excelSeq) // 2026-11-27 序号落库，空值自动补
        excelSeq++
        index.set(k, planList.value.length)
        planList.value.push(newRow)
        targetRows.push(newRow)
        added++
      }
    }

    // 2026-11-26：导入后自动补齐空字段。工单号为空时按 sfaa_t.sfaa022(订单号)
    // + sfaa023(序号) + sfaa010(品号) 主动关联，多张工单空格拼接；同时带出交期/供给数量/日期/PPH。
    // 只填空不覆盖 Excel 已填的值，与「从订单获取」同口径。
    let filled = 0, woFilled = 0
    try {
      const res = await linkWorkOrdersForPlan(
        targetRows.map(r => ({ docNo: r.sfaguc002, docSeq: r.sfaguc005, itemNo: r.sfaguc006 })),
        form.enterpriseCode || '60', form.site || 'NBYL'
      )
      const links = res.data?.list ?? res.data?.data?.list ?? []
      const linkMap = new Map(links.map(l => [`${l.docNo ?? ''}||${l.docSeq ?? ''}||${l.itemNo ?? ''}`, l]))
      for (const row of targetRows) {
        const l = linkMap.get(keyOf(row))
        if (!l) continue
        const before = `${row.sfaguc004}|${row.sfaguc011}`
        const wasWoEmpty = !row.sfaguc008
        if (!row.sfaguc004 || row.sfaguc004 === '0') row.sfaguc004 = l.supplyQty ?? '0'
        if (!row.sfaguc011) row.sfaguc011 = l.deliveryDate || ''
        if (!row.sfaguc008) row.sfaguc008 = l.workOrders || ''
        if (!row.sfaguc009) row.sfaguc009 = l.startDate || ''
        if (!row.sfaguc010) row.sfaguc010 = l.endDate || ''
        if (!row.sfaguc007) row.sfaguc007 = l.pph || ''
        // 2026-11-26 成本中心编号默认取工单成本中心 sfaa068（Excel 已填则不覆盖）
        if (!row.sfaguc016 && l.costCenter) row.sfaguc016 = l.costCenter
        if (wasWoEmpty && row.sfaguc008) woFilled++
        if (`${row.sfaguc004}|${row.sfaguc011}` !== before) filled++
      }
    } catch (err) {
      ElMessage.warning('自动补交期/供给数量/工单号失败，请手工填写: ' + (err.response?.data?.message || err.message))
    }

    planPage.value = 1
    planSelectedRows.value = []
    planTableRef.value?.clearSelection?.()
    // 2026-11-28 主计划导入后立即重过滤左表：已排订单（订单号+序号）不再显示
    setUnfinishedList(unfinishedRawList.value)
    // 2026-12-03：把「工单号+序号留空自动匹配」展开的行数单独提示，便于用户核对是否按预期拆行
    ElMessage.success(`已导入 ${rows.length} 行（覆盖 ${overwritten} 行、新增 ${added} 行）${expanded ? `，自动匹配展开 ${expanded} 行` : ''}${woFilled ? `，自动获取工单号 ${woFilled} 行` : ''}${filled ? `，自动补齐交期/供给 ${filled} 行` : ''}，请核对后点「保存主计划」落库`)
  } catch (err) {
    ElMessage.error('导入 Excel 失败: ' + (err?.message || err))
  } finally {
    importingPlanExcel.value = false
  }
}

/**
 * 主计划档进入编辑模式（2026-11-25 用户口径）：只读时整表禁止任何写操作，
 * 点「编辑」才整体开放（新增/删除/保存/从订单获取/改字段/勾选）。
 * 已保存行主键仍锁死：改主键会让后端按新主键 insert，旧行残留造成重复数据。
 * 按钮 disabled 已做权限控制，这里不再重复校验。
 */
const onEnterPlanEdit = () => {
  planEditable.value = true
  // 进入编辑先清空勾选：只读期不允许勾选，若有残留状态不带入编辑模式
  planSelectedRows.value = []
  planTableRef.value?.clearSelection?.()
  ElMessage.success('已进入编辑模式：可新增/修改/删除，完成后请保存')
}

/** 退出编辑模式：按当前查询条件重新拉取，丢弃未保存修改并回到只读（loadPlanList 内统一复位 planEditable） */
const onExitPlanEdit = async () => {
  // 2026-11-27：按当前（含默认）查询条件重拉，保留日期/成本中心/生产部门过滤，不再回到全表
  await loadPlanList(buildPlanQueryCond())
  ElMessage.info('已退出编辑模式，未保存的修改已放弃')
}

/** 主计划档删除：已保存行调 /deleteSfagucMain 落库，未保存行直接从列表移除 */
const onDeletePlanRows = async () => {
  // 2026-11-25：只读模式禁止删除；按钮已 disabled，这里兜底防止残留勾选绕过
  if (!planEditable.value) return
  // 2026-11-27 行级权限：只能删除「计划员=当前登录账号」或 tiptop 的行；他人计划直接跳过
  const rows = planSelectedRows.value.filter(isPlanRowEditable)
  if (!rows.length) return
  // 2026-11-28 删除主计划行时联动删除右表对应 订单号+订单序号 的排程明细：
  // 先按订单号+序号查右表待删行（用于删除前警示），确认后随主计划删除一并批量删除
  const pairKey = (r) => `${String(r.sfaguc002 ?? '').trim()}||${String(r.sfaguc005 ?? '').trim()}`
  const pairMap = new Map()
  for (const r of rows) {
    const no = String(r.sfaguc002 ?? '').trim()
    const seq = String(r.sfaguc005 ?? '').trim()
    if (no) pairMap.set(`${no}||${seq}`, { no, seq })
  }
  let rightRows = []
  if (pairMap.size) {
    try {
      const res = await batchQuerySfahuc({ pairs: [...pairMap.values()] })
      rightRows = (res.data?.master ?? []).filter(Boolean)
    } catch (e) {
      // 查询失败不阻断主计划删除：仅提示右表联动删除可能不完整
      ElMessage.warning('查询右表待删排程明细失败，本次不会联动删除右表')
    }
  }
  const auditedRightCount = rightRows.filter(r => String(r.sfahucstus ?? '').trim().toUpperCase() === 'Y').length
  const cascadeText = rightRows.length
    ? `，并联动删除右表中对应 订单号/序号 的 ${rightRows.length} 行排程明细` + (auditedRightCount ? `（其中 ${auditedRightCount} 行已审核将被阻止）` : '')
    : ''
  try {
    await ElMessageBox.confirm(`确认删除选中的 ${rows.length} 行主计划？${cascadeText}`, '提示', {
      confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning'
    })
  } catch (e) { return }
  let deleted = 0, removed = 0
  const deletedPairKeys = new Set()
  for (const r of rows) {
    if (!isPlanRowEditable(r)) continue
    if (r._saved) {
      try {
        const res = await deleteSfagucMain({
          ent: form.enterpriseCode || '60', site: form.site || 'NBYL',
          docNo: r.sfaguc002, docSeq: r.sfaguc005, itemNo: r.sfaguc006
        })
        if (res.data?.success === false) throw new Error(res.data?.message || '删除失败')
        deleted++
      } catch (err) {
        ElMessage.error(`删除订单 ${r.sfaguc002 ?? ''} 失败: ` + (err.response?.data?.message || err.message))
        continue
      }
    }
    const idx = planList.value.indexOf(r)
    if (idx >= 0) { planList.value.splice(idx, 1); removed++ }
    deletedPairKeys.add(pairKey(r))
  }
  planSelectedRows.value = []
  planTableRef.value?.clearSelection?.()
  // 联动删除右表：只删主计划删除成功（removed）对应的 订单号+序号；已审核行由后端拦截并返回失败
  let rightDeleted = 0, rightFailed = 0
  if (rightRows.length) {
    const targetRightRows = rightRows.filter(r => deletedPairKeys.has(`${String(r.sfahuc004 ?? '').trim()}||${String(r.sfahuc005 ?? '').trim()}`))
    if (targetRightRows.length) {
      try {
        const res = await batchDeleteSfahuc(targetRightRows.map(r => ({
          sfahucent: form.enterpriseCode || '60',
          sfahucsite: form.site || 'NBYL',
          sfahuc001: r.sfahuc001 ?? '',
          sfahuc002: r.sfahuc002 ?? '',
          sfahuc008: r.sfahuc008 ?? '',
          sfahuc004: r.sfahuc004 ?? '',
          sfahuc005: r.sfahuc005 ?? ''
        })))
        rightDeleted = res.data?.deletedCount ?? 0
        rightFailed = res.data?.failedCount ?? 0
      } catch (e) {
        rightFailed = targetRightRows.length
        ElMessage.error('联动删除右表排程明细失败: ' + (e.response?.data?.message || e.message))
      }
      // 前端同步移除已删除/尝试删除的右表行；已审核失败行会被后端保留，下次查询会恢复
      const removeKeys = new Set(targetRightRows.map(r => `${String(r.sfahuc004 ?? '').trim()}||${String(r.sfahuc005 ?? '').trim()}||${String(r.sfahuc002 ?? '').trim()}`))
      scheduledList.value = scheduledList.value.filter(r => !removeKeys.has(`${String(r.sfahuc004 ?? '').trim()}||${String(r.sfahuc005 ?? '').trim()}||${String(r.sfahuc002 ?? '').trim()}`))
      const keys = new Set()
      for (const r of scheduledList.value) {
        keys.add(`${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`)
      }
      scheduledKeys.value = keys
      rightSelectedRows.value = []
      rightTableRef.value?.clearSelection?.()
    }
  }
  let msg = `已删除 ${deleted} 行主计划，移除 ${removed} 行`
  if (rightRows.length) msg += `；联动删除右表 ${rightDeleted} 行`
  if (rightFailed) msg += `，右表 ${rightFailed} 行删除失败（已审核等被阻止）`
  ElMessage.success(msg)
}

/** 主计划档保存：全量提交（后端按 5 列主键判断 insert/update） */
const onSavePlan = async () => {
  // sfamuc_t 主键=账套+据点+订单号+序号+品号，三者都是 NOT NULL，缺一不可保存
  const invalid = planList.value.filter(r => !String(r.sfaguc002 ?? '').trim()
    || !String(r.sfaguc005 ?? '').trim() || !String(r.sfaguc006 ?? '').trim())
  if (invalid.length) {
    ElMessage.warning(`有 ${invalid.length} 行订单号/序号/品号未填写，无法保存（sfamuc_t 主键列不可为空）`)
    return
  }
  // 2026-12-01 用户要求：线体(sfaguc015)/人数配置(sfaguc017)为必填项；人数 0 视为未配置。
  const missLine = planList.value.filter(r =>
    !String(r.sfaguc015 ?? '').trim() || !String(r.sfaguc017 ?? '').trim() || Number(r.sfaguc017) <= 0)
  if (missLine.length) {
    ElMessage.warning(
      `有 ${missLine.length} 行线体或人数配置未填写，无法保存：\n` +
      missLine.slice(0, 5).map(r => `${r.sfaguc002 ?? ''} 序号${r.sfaguc005 ?? ''}${!String(r.sfaguc015 ?? '').trim() ? '（缺线体）' : ''}${!String(r.sfaguc017 ?? '').trim() || Number(r.sfaguc017) <= 0 ? '（缺人数配置）' : ''}`).join('、') +
      (missLine.length > 5 ? ' 等' : '')
    )
    return
  }
  // 2026-11-28 工单号长度预检：sfamuc_t.sfamuc008 列宽 20 字符，工单号支持多张空格分隔（从订单
  // 获取/Excel 导入一次回填多张），拼接超长会 ORA-12899 报错且只有裸 SQL 提示。
  // 这里提前拦截并点名具体行；DDL 扩宽（sql/sfamuc008_alter.sql，20→200）由 DBA 执行后，
  // 把本常量同步改成 200。
  const WO_MAXLEN = 20
  const woOver = planList.value.filter(r => String(r.sfaguc008 ?? '').trim().length > WO_MAXLEN)
  if (woOver.length) {
    ElMessage.warning(
      `有 ${woOver.length} 行工单号超 ${WO_MAXLEN} 字符（sfamuc_t.sfamuc008 列宽上限），无法保存：\n` +
      woOver.slice(0, 5).map(r => `${r.sfaguc002 ?? ''} 序号${r.sfaguc005 ?? ''}`).join('、') +
      (woOver.length > 5 ? ' 等' : '') +
      '\n请把工单号拆开分多个订单行，或等 DBA 执行列宽扩容脚本后再保存'
    )
    return
  }
  try {
    // 2026-11-27 新增序号列：存量行 sfamucseq 可能为空，保存时用行序号兜底，确保落库不是空/全 0
    const rowsToSave = planList.value.map((r, idx) => {
      const seq = String(r.sfagucseq ?? '').trim()
      return seq ? r : { ...r, sfagucseq: String(idx + 1) }
    })
    const res = await saveSfagucMain(rowsToSave, form.enterpriseCode || '60', form.site || 'NBYL')
    const data = res.data ?? {}
    if (data.success === false) throw new Error(data.message || '保存失败')
    if (data.message) ElMessage.warning(data.message)
    ElMessage.success(`已保存主计划：新增 ${data.inserted ?? 0} 行，更新 ${data.updated ?? 0} 行`)
    // 2026-11-27：保存后按当前查询条件重拉，避免刷新时退回「全表查询」
    await loadPlanList(buildPlanQueryCond())
  } catch (err) {
    ElMessage.error('保存主计划失败: ' + (err.response?.data?.message || err.message))
  }
}

/**
 * 批量展开处理：来源改为主计划排程档勾选行（用户 2026-11-25 口径），
 * 展开计算逻辑不变（仍走 loadBomAndSchedule + onMoveToRight），仅取数来源由左表订单改为主计划表。
 * 2026-11-27 性能优化：阶段一改调后端 /batchQueryOrderBom 批量接口，
 * 一次请求处理所有订单行，共享 BOM 子件缓存 / 批量预查询，比串行 N 次快一个数量级。
 * 再把中间表全部行加入右表；全程弹窗实时显示进度。
 * 用户 2026-11-20 口径：每次批量展开前先清空中间表，避免二次点击重复展开。
 */
const batchExpand = async () => {
  // 2026-11-25 口径：展算前选择来源 = 主计划排程档勾选行（不再取左侧未交订单勾选）
  const selected = planSelectedRows.value
  if (!selected.length) {
    ElMessage.warning('请先在「主计划排程档」勾选要批量展开的行')
    return
  }
  // 2026-11-26：勾选行必须已落库(_saved=true)才能展开。未保存行的主键/工单号只是表格临时值，
  // 展开会取到与库里不一致的数据。保存后按当前查询条件重查并清空勾选，
  // 所以提示用户先保存、再点「编辑」重新勾选后展开。
  const unsaved = selected.filter(r => !r._saved)
  if (unsaved.length) {
    const sample = unsaved.slice(0, 3).map(r => r.sfaguc002 || r.sfaguc006 || '').filter(Boolean).join('、')
    ElMessage.warning(`勾选的 ${unsaved.length} 行主计划尚未保存${sample ? `（如 ${sample}${unsaved.length > 3 ? '…' : ''}）` : ''}，请先点「保存主计划」，再点「编辑」重新勾选后展开`)
    return
  }
  const rows = selected.map(r => ({
    xmdddocno: r.sfaguc002,
    xmddseq: r.sfaguc005,
    xmdd001: r.sfaguc006
  }))
  batching.value = true
  batchProgress.visible = true
  batchProgress.title = '批量展开处理' // 与保存进度条复用同一弹窗，显式设回标题避免残留上一次保存的标题
  // 2026-12-01 重置平滑进度状态：否则第二次展开 _bpTarget 残留上次 100，进度条从 100 卡住不动
  _bpTarget = 0
  _bpCancelRaf()
  batchProgress.percent = 0
  batchProgress.text = `准备批量展开 ${rows.length} 行`
  await nextTick()
  try {
    // 批量展开前先清空中间表（BOM 树）：阶段一用 append:true 逐行累加，
    // 若不清空，二次点击会把上次展开结果重新累加一遍，造成重复展开。
    // 注意：这里不清零 treeSeq 计数器（addTreeIds 内部递增），否则新节点 row-key(tree-N) 与上次相同，
    // Vue 会复用旧 <tr>，el-table 按下标手工加的 hover-row 灰底残留无法清除（项目已记录的坑）。
    bomTree.value = []
    leftCheckedIds.value = new Set()

    // ===== 阶段一（0~40%）：一次调后端批量接口，代替原来串行 N 次 HTTP 请求 =====
    // 2026-12-01 进度优化：后端耗时 ~3s 是最大头，等待期启动软爬升避免进度卡死在 2% 不动
    setBatchProgress(5, `调用批量 BOM 展开接口 (${rows.length} 行)...`)
    const cancelClimb = startProgressClimb(38, 12) // 等待期间缓慢爬到 38%（约 3s 走完）
    const bomReq = {
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      imaf013: '2',   // 主计划排程：只返回自制件
      x_flag: form.hidePhantom ? 'N' : 'Y',
      orders: rows
    }
    let res
    try {
      res = await fetchBatchBomTree(bomReq)
    } finally {
      cancelClimb() // 后端返回（或异常）立即停止软爬升
    }
    if (res.data?.success === false) {
      throw new Error(res.data?.message || '批量 BOM 展开返回失败')
    }
    const rawTree = res.data?.tree ?? res.data?.data?.tree ?? []
    const rawFlat = res.data?.flat ?? res.data?.data?.flat ?? []
    const batchTiming = res.data?.timing
    if (batchTiming) {
      console.log('[batchExpand][后端 TIMING]', JSON.stringify(batchTiming))
    }

    // 处理 BOM 树：与 loadBomAndSchedule 内部逻辑一致
    currentBomItemNo.value = '' // 重新载入 BOM 后清空选中品号，右表高亮随之取消
    const newNodes = addTreeIds(Array.isArray(rawTree) ? rawTree : [])
    bomTree.value = newNodes   // 直接覆盖（前面已清空）

    if (bomTree.value.length === 0) {
      ElMessage.info('未查询到 BOM 结构数据')
    }
    // UPPH + 成本中心默认值填充
    const allNodes = flattenTree(bomTree.value)
    for (const n of allNodes) {
      n.itemNo = n.level === 1 ? (n.bmba001 || '') : (n.bmba003 || '')
      if (!n.sfaa068 && n.imae035) n.sfaa068 = n.imae035
      if (!n.ooefl003 && n.imae035Name) n.ooefl003 = n.imae035Name
    }
    setBatchProgress(45, `填充 UPPH (${allNodes.length} 个节点)...`)
    await fillUpph(allNodes)
    setBatchProgress(50, `BOM 展开完成：${rows.length} 行 → ${allNodes.length} 节点`)

    // ===== 阶段二（50~55%）：一次批量请求加载所有订单在右表已有的排程明细（去重合并，不覆盖） =====
    setBatchProgress(52, `批量查询已排明细 (${rows.length} 行)...`)
    let sfahucRows = []
    try {
      const batchRes = await batchQuerySfahuc({ orders: rows })
      sfahucRows = batchRes.data?.master ?? []
      const tSfahucBatch = batchRes.data?.timing?.totalMs
      if (tSfahucBatch != null) console.log(`[batchExpand][batchQuerySfahuc] 后端 ${tSfahucBatch}ms / ${sfahucRows.length} 行`)
    } catch (e) {
      console.warn('[batchExpand] batchQuerySfahuc 失败，降级串行:', e?.message)
      // 降级：如果批量接口挂了，回退串行（保证不阻塞业务）
      for (let i = 0; i < rows.length; i++) {
        await loadScheduled(rows[i].xmdddocno ?? '', rows[i].xmddseq ?? '', { append: true })
      }
      setBatchProgress(58, `降级串行加载已排明细：右表 ${scheduledList.value.length} 行`)
    }
    if (sfahucRows.length) {
      // 和 loadScheduled 完全相同的处理：日期截断 + _origin 快照 + 合并
      const loaded = sfahucRows.map(r => {
        const row = { ...r,
          sfahuc006: toDateStr(r.sfahuc006),
          sfahuc007: toDateStr(r.sfahuc007),
          sfahuc022: toDateStr(r.sfahuc022),
          _woOptions: null, _woLoading: false }
        row._origin = saveFieldsOf(row)
        return row
      })
      const rowKey = (r) => `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`
      const merged = new Map()
      for (const r of scheduledList.value) merged.set(rowKey(r), r)
      for (const r of loaded) merged.set(rowKey(r), r)
      scheduledList.value = Array.from(merged.values())
      scheduledList.value.sort((a, b) => String(a?.sfahuc002 ?? '').localeCompare(String(b?.sfahuc002 ?? ''), 'zh-CN', { numeric: true }))
      rightPage.value = 1
      scheduledKeys.value = new Set(scheduledList.value.map(r => `${r.sfahuc004 ?? ''}||${r.sfahuc005 ?? ''}||${r.sfahuc002 ?? ''}`))
      await fillLoadedRowExtras()
      setBatchProgress(58, `已排明细合并：右表 ${scheduledList.value.length} 行`)
    }

    // ===== 阶段三（75~100%）：中间表所有行一次性加入右表（复用点 > 的完整逻辑） =====
    const middleRows = flattenBom(bomTree.value)
    if (!middleRows.length) {
      setBatchProgress(100, 'BOM 展开结果为空，未加入排程明细')
      ElMessage.warning('BOM 展开结果为空，未加入排程明细')
      return
    }
    leftCheckedIds.value = new Set(middleRows.map(n => n.id))
    await nextTick()
    // 2026-11-27 主表层级1日期映射：键=订单号||品号（onMoveToRight 里层级1 itemNo=bmba001=主表品号）
    const topDates = new Map()
    for (const p of selected) {
      topDates.set(`${p.sfaguc002 ?? ''}||${p.sfaguc006 ?? ''}`, {
        start: String(p.sfaguc009 ?? '').trim(), end: String(p.sfaguc010 ?? '').trim(),
        delivery: String(p.sfaguc011 ?? '').trim()
      })
    }
    await onMoveToRight({
      rows: middleRows,
      silent: true,
      topDates,
      onProgress: (p, text) => setBatchProgress(55 + Math.round(p * 0.45), text)
    })
    // 2026-11-27 批量展开：把主表(勾选行)的开工/完工日期(sfaguc009/010)带到右表对应的层级1行
    // 预计开工/完工(sfahuc006/007)。按 订单号+序号+品号 匹配层级1(sfahuc026='1')行；主表日期为空则不覆盖，
    // 避免把 BOM 带出的工单日期清掉。
    // 后置兜底：库里已有的层级1行（sfahuc026 可能为空）也按 订单号+品号 覆盖，
    // 品号为主表成品品号，通常只对应层级1行，不会误改下阶。
    let dateFilled = 0
    for (const row of scheduledList.value) {
      const d = topDates.get(`${row.sfahuc004 ?? ''}||${row.sfahuc002 ?? ''}`)
      if (!d || (!d.start && !d.end && !d.delivery)) continue
      if (d.start) row.sfahuc006 = d.start
      if (d.end) row.sfahuc007 = d.end
      if (d.delivery) row.deliveryDate = d.delivery
      dateFilled++
    }
    const backendMs = batchTiming?.totalMs != null ? `，后端耗时 ${batchTiming.totalMs}ms` : ''
    setBatchProgress(100, `批量展开完成：${rows.length} 行 → ${middleRows.length} 个 BOM 节点${dateFilled ? `，层级1日期已带出 ${dateFilled} 行` : ''}${backendMs}`)
    ElMessage.success(`批量展开完成：${rows.length} 行，BOM 节点 ${middleRows.length} 个${backendMs}`)
    // 2026-11-27 批量展开完成后自动显示右表：右表若折叠则展开并重算高度，避免用户还要手动点「显示排程」
    if (rightCollapsed.value) {
      toggleRight()
      await nextTick()
      measureTableHeight()
    }
    // 来源改为主计划勾选行后，不再清空左侧订单勾选（用户后续可能用它「加入主计划」）
  } catch (err) {
    setBatchProgress(100, '批量展开失败')
    ElMessage.error('批量展开失败: ' + (err.response?.data?.message || err.message))
  } finally {
    batching.value = false
    setTimeout(() => { batchProgress.visible = false }, 1200)
  }
}
</script>

<style scoped>
.schedule-page {
  height: 100%;
  padding: 0px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #f5f7fa;
}

.basic-card,
.tree-card {
  flex-shrink: 0;
  margin-bottom: 0;
  padding: 0px;
}

.basic-card {
  /* 高度随表头字段自动增长（现已包含未出货订单查询条件） */
  height: auto;
  border: none;
  box-shadow: none;
}

/* 去除卡片内边距，第一行与卡片边框贴紧 */
.basic-card :deep(.el-card__body) {
  padding-top: 0;
  padding-bottom: 0;
}

/* 单身字体 12px */
.tree-card :deep(.el-table) {
  font-size: 12px;
}

.tree-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.tree-card :deep(.el-table) {
  flex: none;
}

/* 左右双表并排：左 BOM 树 + 右排程明细 */
.tables-wrap {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
}

.tables-wrap .left-panel {
  flex: 0 0 auto;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

/* 最左侧未出货订单明细表面板 */
.tables-wrap .unfinished-panel {
  flex: 0 0 auto;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}
/* 2026-12-01 左表表头四行：订单来源行 + 单头迁移来的查询条件三行；表格高度在 measureTableHeight 中同步扣减 */
.tables-wrap .unfinished-panel .unfinished-toolbar {
  flex: 0 0 112px;
  height: 112px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 0 6px;
  background: #f8fafc;
  border-bottom: 1px solid #ebeef5;
  overflow: hidden;
  white-space: nowrap;
}
.tables-wrap .unfinished-panel .unfinished-toolbar .left-toolbar-row {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  min-width: 0;
}

.tables-wrap .unfinished-panel .unfinished-pagination {
  flex: 0 0 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding-right: 6px;
  background: #fff;
  border-top: 1px solid #ebeef5;
}
/* 主计划排程档面板（2026-11-25）：顶部工具栏 28px + 底部分页 40px，表格高度在 measureTableHeight 中扣 68px */
.tables-wrap .plan-panel {
  flex: 0 0 auto;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
  border-right: 1px solid #ebeef5;
}
/* 2026-12-01 主计划表头两行：查询条件一行 + 功能按钮一行 */
.tables-wrap .plan-panel .plan-toolbar {
  flex: 0 0 56px;
  height: 56px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 0;
  padding: 0 6px;
  background: #f8fafc;
  border-bottom: 1px solid #ebeef5;
  overflow: hidden;
  white-space: nowrap;
}
.tables-wrap .plan-panel .plan-toolbar .plan-toolbar-row {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  min-width: 0;
}
/* 2026-12-01 排程起止日期固定 230px：外层容器锁宽+内部输入 min-width:0，
   否则 Element Plus daterange 的两个日期输入会把 flex 行撑开（表现为「自动宽度」） */
.tables-wrap .plan-panel .plan-toolbar .plan-date-wrap {
  flex: 0 0 230px;
  width: 230px;
  min-width: 0;
  overflow: hidden;
}
.tables-wrap .plan-panel .plan-toolbar .plan-date-wrap :deep(.el-date-editor) {
  width: 100% !important;
  min-width: 0 !important;
  flex: 1 1 0 !important;
  /* 2026-12-01 给清空 X 预留右侧空间：不预留时 230px 下 X 会被裁掉一半 */
  padding-right: 18px !important;
}
/* 2026-12-01 修复清空 X 被挤没：两个日期输入改为可压缩的 flex 项，
   分隔符/图标/清空按钮固定占位，避免 230px 宽度下清空图标被溢出裁剪 */
.tables-wrap .plan-panel .plan-toolbar .plan-date-wrap :deep(.el-range-input) {
  width: 0 !important;
  min-width: 0 !important;
  flex: 1 1 0 !important;
}
.tables-wrap .plan-panel .plan-toolbar .plan-date-wrap :deep(.el-range-separator),
.tables-wrap .plan-panel .plan-toolbar .plan-date-wrap :deep(.el-range__icon),
.tables-wrap .plan-panel .plan-toolbar .plan-date-wrap :deep(.el-range__close-icon) {
  flex: 0 0 auto !important;
  width: 18px !important;
  height: 18px !important;
  min-width: 18px !important;
  margin: 0 2px !important;
}
.tables-wrap .plan-panel .plan-toolbar .el-button,
.tables-wrap .plan-panel .plan-toolbar .el-input {
  flex: 0 0 auto;
}
/* 2026-11-28 主计划新增行「订单号」下拉选项：对齐左表列次序（订单号/序/品号/品名/未交量/交期/客户/业务员/成本中心） */
.plan-order-opt {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 640px;
  font-size: 12px;
  line-height: 22px;
  white-space: nowrap;
}
.plan-order-opt span {
  flex: 0 0 auto;
  overflow: hidden;
  text-overflow: ellipsis;
}
.plan-order-opt .po-doc { width: 130px; font-weight: 600; }
.plan-order-opt .po-seq { width: 32px; text-align: center; }
.plan-order-opt .po-item { width: 130px; }
.plan-order-opt .po-name { flex: 1 1 auto; min-width: 120px; }
.plan-order-opt .po-qty { width: 76px; text-align: right; color: #c0392b; }
.plan-order-opt .po-date { width: 84px; }
.plan-order-opt .po-cust { width: 110px; }
.plan-order-opt .po-sal { width: 64px; }
.plan-order-opt .po-dept { width: 110px; }
/* 2026-12-01 主计划必填列表头红 * */
.plan-req { color: #f56c6c; font-weight: 600; }
/* 2026-12-01 列头风格（与物料请购追踪一致）：拖拽/排序/筛选图标 + 右键列设置菜单 */
.hdr-inner { position: relative; display: flex; align-items: center; width: 100%; height: 100%; cursor: move; user-select: none; }
.hdr-label { flex: 1 1 auto; min-width: 0; padding-right: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hdr-filter, .hdr-sort { flex: 0 0 auto; display: inline-flex; align-items: center; justify-content: center; width: 14px; height: 14px; cursor: pointer; color: #909399; }
.hdr-filter:hover, .hdr-sort:hover { color: #409eff; }
.hdr-filter.is-active, .hdr-sort.is-active { color: #409eff; font-weight: bold; }
.hdr-filter-body { display: flex; flex-direction: column; gap: 8px; }
.hdr-filter-row { display: flex; align-items: center; gap: 6px; }
.hdr-filter-row .el-input { flex: 1 1 auto; }
.hdr-colmenu { position: fixed; z-index: 4000; width: 320px; background: #fff; border: 1px solid #dcdfe6; border-radius: 4px; box-shadow: 0 2px 12px rgba(0,0,0,.15); }
.hdr-colmenu-head, .hdr-colmenu-foot { display: flex; align-items: center; justify-content: space-between; padding: 8px 10px; border-bottom: 1px solid #ebeef5; font-size: 12px; font-weight: 600; }
.hdr-colmenu-foot { border-bottom: none; border-top: 1px solid #ebeef5; justify-content: flex-end; gap: 8px; }
.hdr-colmenu-ops { display: flex; gap: 6px; }
.hdr-colmenu-body { max-height: 360px; overflow-y: auto; padding: 6px 10px; }
.hdr-colmenu-item { display: flex; align-items: center; justify-content: space-between; gap: 6px; min-height: 24px; font-size: 12px; }
.hdr-colmenu-fixed { display: flex; align-items: center; gap: 4px; }
/* 2026-12-01 Excel 式单三角筛选面板 */
/* 2026-12-01 Excel 同款：箭头绝对定位在表头右下角，不参与文字排布、不占字符宽度 */
.hdr-auto { position: absolute; right: 0; bottom: 0; display: inline-flex; align-items: center; justify-content: center; width: 12px; height: 12px; cursor: pointer; color: #909399; font-size: 10px; line-height: 1; }
.hdr-auto:hover { color: #409eff; }
/* 2026-12-01 用户要求：无筛选时显示小三角 ▾，有筛选/排序生效时变成 Excel 同款「纺锤(沙漏)」形 ⧖ */
.hdr-auto.is-active { color: #409eff; font-size: 0; }
.hdr-auto.is-active::before { content: '⧖'; font-size: 14px; line-height: 1; }
/* 2026-12-01 用户要求：仅主计划表头右下角三角为白色（含悬停/筛选生效状态），右表保持原色 */
.hdr-auto-plan, .hdr-auto-plan:hover, .hdr-auto-plan.is-active { color: #fff; text-shadow: 0 0 1px rgba(0,0,0,.35); }
.hdr-auto-body { display: flex; flex-direction: column; gap: 6px; }
.hdr-auto-actions { display: flex; align-items: center; justify-content: space-between; }
.hdr-auto-sep { height: 1px; background: #ebeef5; margin: 2px 0; }
.hdr-auto-sub { font-size: 12px; color: #606266; }
.hdr-auto-checks { display: flex; flex-direction: column; gap: 2px; max-height: 220px; overflow-y: auto; padding: 4px 2px; }
.hdr-auto-checks .el-checkbox { height: 22px; margin-right: 0; }
.hdr-auto-foot { display: flex; justify-content: flex-end; border-top: 1px solid #ebeef5; padding-top: 6px; }
.tables-wrap .plan-panel .plan-selected-count {
  margin-left: 8px;
  font-size: 11px;
  color: #409eff;
  white-space: nowrap;
}
.tables-wrap .plan-panel .plan-tip {
  margin-left: auto;
  font-size: 11px;
  color: #909399;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.tables-wrap .plan-panel .plan-pagination {
  flex: 0 0 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding-right: 6px;
  background: #fff;
  border-top: 1px solid #ebeef5;
}
/* 右表分页条：同左表，固定 40px 高、右对齐；表格高度在 measureTableHeight 中扣掉这 40px */
.tables-wrap .right-panel .right-pagination {
  flex: 0 0 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding-right: 6px;
  background: #fff;
  border-top: 1px solid #ebeef5;
}

/* 约束表格不溢出所在面板，避免遮挡中间的拖拽把手 */
.tables-wrap .left-panel > :deep(.el-table),
.tables-wrap .right-panel > :deep(.el-table) {
  width: 100% !important;
  max-width: 100% !important;
}

/* 拖拽把手：位于两表之间，拖动调整左表宽度（与车间计划排程同款） */
.tables-wrap .splitter {
  flex: 0 0 6px;
  cursor: col-resize;
  background: transparent;
  transition: background-color 0.2s;
}
.tables-wrap .splitter:hover,
.tables-wrap .splitter:active {
  background: #409eff;
}

/* 折叠态侧栏窄条：2026-11-26 按用户要求收窄为 5px 细条。
   宽度不足以容纳竖排文字/箭头，故隐藏其内容、只留可点击细条；hover 变蓝 + title 提示展开哪个表。 */
.tables-wrap .collapsed-strip {
  flex: 0 0 5px;
  width: 5px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  cursor: pointer;
  background: #f5f7fa;
  border: 1px solid #ebeef5;
  color: #909399;
  transition: background-color 0.2s, color 0.2s;
}
.tables-wrap .collapsed-strip:hover {
  background: #409eff;
  color: #fff;
}
.tables-wrap .collapsed-strip .el-icon,
.tables-wrap .collapsed-strip .strip-text {
  display: none;
}

.tables-wrap .right-panel {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}
/* 2026-11-26 右表查询条件区：工具栏下方一行 32px，5 条件 + 查询/重置 */
.tables-wrap .right-panel .right-filter-bar {
  flex: 0 0 32px;
  height: 32px;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 6px;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
  overflow: hidden;
  white-space: nowrap;
}
.tables-wrap .right-panel .right-filter-hint {
  font-size: 11px;
  color: #909399;
  margin-left: 4px;
}
/* 2026-11-26 右表工具栏：与左表/主计划工具栏同款 28px，保存按钮放这里（原在勾选列 header 内不可见） */
.tables-wrap .right-panel .right-toolbar {
  flex: 0 0 28px;
  height: 28px;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 6px;
  background: #f8fafc;
  border-bottom: 1px solid #ebeef5;
  overflow: hidden;
  white-space: nowrap;
}

/* 让 el-table 自带的横向滚动条始终显示，
   避免竖向滚动到底才看到横向滚动条。
   仅在列宽总和超过容器时生效。 */
.tree-card :deep(.el-table__body-wrapper),
.tree-card :deep(.el-table__inner-wrapper),
.tree-card :deep(.el-scrollbar__wrap) {
  overflow-x: auto;
}

/* 去除卡片内边距，单身表与卡片边框贴紧 */
.tree-card :deep(.el-card__body) {
  padding: 0;
  display: flex;
  flex: 1;
  min-height: 0;
}

/* 右侧排程明细表标题行也居中、40px；表头文字过长自动换行 */
.tables-wrap .right-panel :deep(.el-table th.el-table__cell > .cell) {
  text-align: center;
  min-height: 40px;
  line-height: 20px;
  white-space: normal;
  word-break: break-all;
}
.tables-wrap .right-panel :deep(.el-table th.el-table__cell) {
  height: auto;
}

/* 明细表（未出货/BOM/排程）表头背景蓝色 */
.tables-wrap :deep(.el-table th.el-table__cell) {
  background-color: #1e90ff !important;
  color: #fff;
}

/* 表单行高 30px：输入框 20px，行间距为 0 */
.basic-form :deep(.el-form-item) {
  margin-bottom: 0;
}

/* 单头字段紧凑：列宽收缩到内容宽度，字段之间零空隙 */
.basic-form :deep(.el-row.tight-row) {
  flex-wrap: wrap;
  margin: 0;
  padding: 0;
}
.basic-form :deep(.el-row.tight-row) > .el-col {
  flex: 0 0 auto;
  width: auto;
  max-width: none;
  margin: 0;
  padding: 0;
}
.basic-form :deep(.el-row.tight-row) .el-form-item {
  margin: 0;
  padding: 0;
  align-items: center;
}
.basic-form :deep(.el-row.tight-row) .el-form-item__label {
  margin: 0;
  padding: 0;
  height: 25px;
  line-height: 25px;
  display: inline-flex;
  align-items: center;
  justify-content: flex-start;
  /* 覆盖 Element 按最长标签统一设的 label-width:auto 内联宽度，
     让每个标签宽度随自身文字收缩，消除标签与文本框之间的空隙 */
  width: auto !important;
  max-width: none !important;
}
.basic-form :deep(.el-row.tight-row) .el-form-item__content {
  margin: 0;
  padding: 0;
  align-items: center;
  line-height: 25px;
}
/* 日期选择器外层容器高度与输入框保持一致，避免标签与文本框上下错位 */
.basic-form :deep(.el-row.tight-row) .el-date-editor {
  height: 25px;
  min-height: 25px;
  line-height: 25px;
}

/* 单头字体 12px */
.basic-form :deep(.el-form-item__label),
.basic-form :deep(.el-input__inner),
.basic-form :deep(.el-input),
.basic-form :deep(.el-date-picker),
.basic-form :deep(.el-date-editor),
.basic-form :deep(.el-select),
.basic-form :deep(.el-select__wrapper),
.basic-form :deep(.el-select-v2),
.basic-form :deep(.el-button) {
  font-size: 12px;
}

/* 日期起止之间的分隔符 */
.range-sep {
  margin: 0 4px;
  color: #909399;
}

/* 文本框 / 选择框 高度 25px */
.basic-form :deep(.el-input__wrapper),
.basic-form :deep(.el-select__wrapper),
.basic-form :deep(.el-select-v2__wrapper),
.basic-form :deep(.el-date-editor.el-input__wrapper) {
  min-height: 25px;
  height: 25px;
  padding-top: 0;
  padding-bottom: 0;
}

/* 表格紧凑：减小单元格内边距 */
.tree-card :deep(.el-table .cell) {
  padding: 0 4px;
}

.tree-card :deep(.el-table th.el-table__cell) {
  padding: 0;
}

/* 标题行高 40px */
.tree-card :deep(.el-table th.el-table__cell > .cell) {
  height: 40px;
  line-height: 40px;
}

/* 结案行（成本结案 M / 生管结案 C）背景蓝色 */
/* 左侧 BOM 表动态日期列：表头（日期+周几） */
.schedule-page :deep(.el-table .date-col-header) {
  display: flex;
  flex-direction: column;
  align-items: center;
  line-height: 1.2;
}
.schedule-page :deep(.el-table .date-col-date) {
  font-weight: 600;
}
.schedule-page :deep(.el-table .date-col-week) {
  font-size: 12px;
  color: #fff;
}

/* 左侧 BOM 表动态日期列单元格：蓝色背景文本框 */
.schedule-page :deep(.el-table .bom-date-cell .el-input__wrapper),
.schedule-page :deep(.el-table .bom-date-cell .el-input__inner) {
  background-color: #cfe3ff !important;
  text-align: center;
  font-weight: 600;
  padding: 0 4px;
}
.schedule-page :deep(.el-table .bom-date-cell .el-input__wrapper:hover) {
  box-shadow: 0 0 0 1px #6aa8ff inset;
}

/* 左侧 BOM 表中：品号列（树形目录列）ddkpsj（可排数量）<= 0 已排完 → 浅蓝背景 */
.tables-wrap .left-panel :deep(.el-table .bom-done-cell) {
  background-color: #cfe3ff !important;
}

/* 右侧明细表：品号与中间表当前选中行相同的行 → 浅蓝背景 */
.tables-wrap .right-panel :deep(.el-table .right-hit-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 中间 BOM 表：订单号+订单序号 与右表选中行相同的行 → 浅蓝背景 */
.tables-wrap .left-panel :deep(.el-table .bom-hit-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 最左侧未出货订单表：wpsl <= 0 的行 → 浅蓝背景 */
.tables-wrap .unfinished-panel :deep(.el-table .wpsl-zero-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 右侧明细表：可排数量为 0 的行 → 字体颜色变淡 */
.tables-wrap .right-panel :deep(.el-table .right-zero-row > td.el-table__cell) {
  color: #a8a8a8 !important;
}
/* 右侧明细表：未排完（可排数量 > 0）的行 → 字体加深 */
.tables-wrap .right-panel :deep(.el-table .right-active-row > td.el-table__cell) {
  color: #000000 !important;
  font-weight: 600;
}

/* 中间 BOM 表：关闭 hover 变灰。
 * element-plus 对 hover-row 是按行下标直接改 DOM class（树形表展开/收起或数据刷新后行序变化会残留，
 * 表现为多行浅灰底），且与「只有当前选中行才灰色」的预期不符，故 hover 不再变色，选中态只用 current-row 灰底 */
.tables-wrap .left-panel :deep(.el-table__body tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__body tr:hover > td.el-table__cell) {
  background-color: transparent;
}

/* 单击选中的当前行：灰色背景（优先级高于结案蓝，最后点击的为准） */
.tree-card :deep(.el-table__body tr.current-row > td.el-table__cell),
.tree-card :deep(.el-table .current-row),
.tree-card :deep(.el-table .current-row td) {
  background-color: #e0e0e0 !important;
}

/* 人工改动过的行 / 保存失败的行：黄色背景（优先级高于选中灰、命中蓝）
 * 用户 2026-11-20 口径：一眼看出改了哪些行；新插入行不算改动、不标黄（否则批量展开后全屏黄） */
.tables-wrap .right-panel :deep(.el-table__body tr.save-error-row > td.el-table__cell),
.tables-wrap .right-panel :deep(.el-table .save-error-row td) {
  background-color: #fff176 !important;
}

/* BOM 行表头：按钮靠左 */
.tree-card :deep(.el-table th.el-table__cell > .cell > .el-button) {
  vertical-align: middle;
}

/* 右表工单号下拉：选项右侧的工单数量 */
.wo-opt-qty {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}

/* 右表工单号下拉：选项右侧的工单状态码（中文） */
.wo-opt-status {
  margin-left: 10px;
  color: #409eff;
  font-size: 12px;
}

/* 右表工单号下拉：加宽弹层以容纳多列；各列样式 */
.wo-popper {
  min-width: 940px !important;
}
.wo-opt-docno {
  font-weight: 600;
  color: #303133;
}
.wo-opt-start,
.wo-opt-end {
  margin-left: 10px;
  color: #606266;
  font-size: 12px;
}
.wo-opt-srcno,
.wo-opt-srcseq,
.wo-opt-orderqty {
  margin-left: 10px;
  color: #606266;
  font-size: 12px;
}
.wo-opt-flag {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}
.wo-opt-flag.is-default {
  color: #67c23a;
  font-weight: 600;
}

.tree-card :deep(.el-table td.el-table__cell) {
  padding: 2px 0;
}

.tree-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

/* 所有表头文字居中（单元格数据的对齐方式保持不变） */
.tree-card :deep(.el-table th.el-table__cell > .cell) {
  text-align: center;
}

.item-no {
  font-weight: 600;
}

.item-sep {
  color: #c0c4cc;
  margin: 0 6px;
}

.item-name {
  color: #303133;
}

.item-seq {
  color: #606266;
}

.item-unit {
  color: #67c23a;
  font-weight: 500;
}

.card-title {
  font-weight: 600;
  font-size: 16px;
}



.basic-form {
  padding-right: 16px;
}

.form-btn-row {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
}

/* 四个操作按钮成组并居中 */
.form-btn-row .op-btns {
  grid-column: 2;
  display: inline-flex;
  align-items: center;
  justify-self: center;
}

/* 单头工单绑定 JSON 文本框 */
.form-btn-row .wo-bind-json {
  grid-column: 3;
  justify-self: end;
  min-width: 0;
}
.form-btn-row .wo-bind-json :deep(.el-textarea__inner) {
  font-size: 12px;
  line-height: 1.4;
  /* 2026-11-26：配合内联宽2px，把 textarea 内框高也压到3px（覆盖 Element 默认 min-height/padding） */
  height: 3px;
  min-height: 3px;
  padding: 0;
}

/* 必填项粉色背景 */
.required-field :deep(.el-input__wrapper) {
  background-color: #ffc0cb;
  box-shadow: 0 0 0 1px #ff69b4 inset;
}

/* 右键菜单 */
.ctx-menu {
  position: fixed;
  z-index: 3000;
  min-width: 170px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.12);
  padding: 4px 0;
  font-size: 12px;
}

.ctx-menu-item {
  padding: 7px 16px;
  cursor: pointer;
  white-space: nowrap;
  color: #303133;
}

.ctx-menu-item:hover {
  background: #ecf5ff;
  color: #409eff;
}

/* BOM 行列头单元格：按钮水平 + 垂直居中（表头行被其它列撑高时仍居中） */
:deep(.bom-head-cell) {
  vertical-align: middle;
}

:deep(.bom-head-cell .cell) {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 32px;
}
</style>

<!-- 补货策略等下拉框弹出层会被 teleport 到 body，scoped 样式无法命中，需全局规则 -->
<style>
.el-select-dropdown__item {
  font-size: 12px;
}
</style>
