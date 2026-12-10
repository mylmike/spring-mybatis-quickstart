<template>
  <div class="schedule-page" :class="{ 'embedded-mode': embedded }">
    <el-card class="basic-card" shadow="never" v-if="!embedded">
      <el-form :model="form" label-width="auto" class="basic-form">
        <el-row :gutter="0" class="tight-row" style="justify-content: flex-start;">
          <el-col :span="3" style="display: none;">
            <el-form-item label="企业代码" required class="required-field">
              <el-input v-model="form.enterpriseCode" style="width: 50px;" />
            </el-form-item>
          </el-col>
          <el-col :span="3" style="display: none;">
            <el-form-item label="营运据点">
              <el-input v-model="form.site" clearable style="width: 70px;" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="订单号">
              <el-input v-model="form.customerOrderNo" clearable @keyup.enter="loadBomTree" style="width: 160px;" />
            </el-form-item>
          </el-col>
          <el-col :span="3">
            <el-form-item label="订单序号">
              <el-input v-model="form.orderSeq" clearable style="width: 50px;" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="品号">
              <el-input v-model="form.itemNo" clearable @keyup.enter="loadBomTree" style="width: 100px;" />
            </el-form-item>
          </el-col>
          <el-col :span="3">
            <el-form-item label="品名">
              <el-input v-model="form.productName" clearable style="width: 120px;" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="业务员">
              <el-input v-model="form.salesman" clearable style="width: 130px;" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="0" class="tight-row" style="margin-top: 5px;">
          <el-col :span="5">
            <el-form-item label="订单日期">
              <el-date-picker v-model="form.orderDateStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 130px;" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.orderDateEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 130px;" />
            </el-form-item>
          </el-col>
          <el-col :span="5">
            <el-form-item label="交货日期">
              <el-date-picker v-model="form.deliveryDateStart" type="date" placeholder="起" value-format="YYYY-MM-DD" style="width: 130px;" />
              <span class="range-sep">~</span>
              <el-date-picker v-model="form.deliveryDateEnd" type="date" placeholder="止" value-format="YYYY-MM-DD" style="width: 130px;" />
            </el-form-item>
          </el-col>
          <el-col :span="5">
            <el-form-item label="补货策略">
              <el-select v-model="form.replenishStrategy" multiple collapse-tags clearable placeholder="全部" style="width: 160px;">
                <el-option label="采购件" value="1" />
                <el-option label="自制件" value="2" />
                <el-option label="委外件" value="3" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <el-form-item label="不展示虚拟件">
              <el-checkbox v-model="form.hidePhantom" />
            </el-form-item>
          </el-col>
          <el-col :span="4">
            <!-- 默认勾选：向后端传 imaf013='1'（只返回采购件），并因树结构被破坏而强制平铺 -->
            <el-form-item label="只展开采购件">
              <el-checkbox v-model="onlyPurchase" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row>
          <el-col :span="24">
            <div class="form-btn-row">
              <span class="op-btns">
                <el-button type="primary" size="small" icon="Search" v-if="canFunc(MODULE.MATERIAL_SCHEDULE, FUNC.QUERY)" @click="loadBomTree" style="height: 20px; padding: 0 14px; font-size: 13px;">查询</el-button>
                <el-button color="#a0cfff" size="small" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canFunc(MODULE.MATERIAL_SCHEDULE, FUNC.EDIT)" @click="onMoveToRight">&gt;</el-button>
                <el-button color="#f0d2a0" size="small" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canFunc(MODULE.MATERIAL_SCHEDULE, FUNC.EDIT)" @click="onMoveToLeft">&lt;</el-button>
                <el-button color="#95d3af" size="small" style="height: 20px; padding: 0 14px; font-size: 13px; color: #fff;" v-if="canFunc(MODULE.MATERIAL_SCHEDULE, FUNC.SAVE)" @click="onSaveSchedule">保存</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleUnfinished">{{ unfinishedCollapsed ? '显示订单' : '隐藏订单' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleMiddle">{{ middleCollapsed ? '显示BOM' : '隐藏BOM' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleRight">{{ rightCollapsed ? '显示物料计划' : '隐藏物料计划' }}</el-button>
              </span>
            </div>
          </el-col>
        </el-row>
      </el-form>
    </el-card>

    <el-card class="tree-card" shadow="never">
      <div class="tables-wrap" ref="tablesWrapRef">
        <!-- 折叠态：最左侧窄条，点击展开 -->
        <div v-if="!embedded && unfinishedCollapsed" class="collapsed-strip" @click="toggleUnfinished" title="展开未交订单">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">未交订单</span>
        </div>
        <!-- 最左侧：未出货订单明细表（/queryUnfinishedOrders） -->
        <div v-if="!embedded" v-show="!unfinishedCollapsed" class="unfinished-panel" :style="{ width: unfinishedWidth + 'px' }" @contextmenu="onTableContextMenu">
          <el-table
            ref="unfinishedTableRef"
            :data="unfinishedList"
            border
            :height="unfinishedTableHeight"
            highlight-current-row
            :row-class-name="unfinishedRowClassName"
            v-loading="unfinishedLoading"
            @row-contextmenu="onRowContextMenu"
            @row-click="onUnfinishedRowClick"
          >
            <el-table-column prop="xmdddocno" label="订单号" width="120" sortable show-overflow-tooltip />
            <el-table-column prop="xmddseq" label="订单序号" width="50" align="center" sortable />
            <el-table-column prop="xmdd001" label="品号" width="100" sortable show-overflow-tooltip />
            <el-table-column prop="gzcbl004" label="补货策略" width="40" align="center" sortable :formatter="formatMakeType" />
            <el-table-column prop="imaal003" label="品名" width="160" sortable show-overflow-tooltip />
            <el-table-column prop="xmdd006" label="订单量" width="70" align="right" sortable :formatter="formatQty" />
            <el-table-column prop="xmdd014" label="已出货量" width="70" align="right" sortable :formatter="formatQty" />
            <el-table-column prop="undqty" label="未交量" width="70" align="right" sortable :formatter="formatQty" />
            <el-table-column prop="xmdd011" label="订单交期" width="80" sortable :formatter="formatDate" />
            <el-table-column prop="customerName" label="客户" width="80" sortable show-overflow-tooltip />
            <el-table-column prop="ooag011" label="业务员" width="50" sortable show-overflow-tooltip />
          </el-table>
        </div>
        <div v-if="!embedded && !unfinishedCollapsed && !middleCollapsed" class="splitter" @mousedown="startDragUnfinished"></div>
        <!-- 折叠态：中间 BOM 工单表窄条，点击展开 -->
        <div v-if="!embedded && middleCollapsed" class="collapsed-strip" @click="toggleMiddle" title="展开BOM工单表">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">BOM工单</span>
        </div>
        <div v-if="!embedded" v-show="!middleCollapsed" class="left-panel" :style="leftPanelStyle" @contextmenu="onTableContextMenu">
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
            <!-- BOM 行作为树形目录列(带展开箭头与缩进)：自适应列宽，最小 150 防止表头/缩进被压窄 -->
            <el-table-column label="BOM 行" fixed="left" :width="bomColWidth" label-class-name="bom-head-cell">
              <template #header>
                <!-- 整个表头可点击切换「日期图」展开/收起（默认折叠，折叠时不渲染动态日期列）；
                     图标按钮用 @click.stop 防止冒泡触发切换 -->
                <div class="bom-head-tools" @click="toggleDateChart" style="cursor:pointer; user-select:none;">
                  <span class="bom-head-title">BOM 行<span class="date-toggle-icon">{{ showDateChart ? '▾' : '▸' }}</span></span>
                  <!-- 只保留图标，功能说明用 title 悬浮提示 -->
                  <el-button size="small" :title="expandAll ? '全部收起' : '全部展开'" @click.stop="toggleExpand">
                    <el-icon :size="14" style="vertical-align: middle;">
                      <Expand v-if="!expandAll" />
                      <Fold v-else />
                    </el-icon>
                  </el-button>
                  <!-- 只保留图标：树形时显示 List(切平铺)，平铺时显示 Share(切树形)，说明用 title 悬浮 -->
                  <el-button size="small" :title="treeMode ? '平铺显示' : '按树型目录展开'" :disabled="onlyPurchase" @click.stop="toggleTreeMode">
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
                  :disabled="!isPurchase(row)"
                  @change="(val) => onToggleLeftRow(row, val)"
                />
              </template>
            </el-table-column>
            <!-- 行号：按展开顺序从 1 依次递增 -->
            <el-table-column label="行号" width="30" align="center" fixed="left">
              <template #default="{ row }">{{ rowNoOf(row) }}</template>
            </el-table-column>
            <el-table-column prop="imaf013" label="补货策略" width="80" align="center" :formatter="formatMakeType" fixed="left" />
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
        <el-table-column prop="pmdbdocno" label="请购单号" width="140" />
        <el-table-column prop="sfaadocno" label="工单号" width="140" />
        <el-table-column prop="sfaa068" label="成本中心" width="60" />
        <el-table-column prop="xmdd011" label="出货日期" width="120" />
        <el-table-column prop="pmdb030" label="请购单需求日期" width="120" :formatter="formatDate" />
        <el-table-column prop="sfaa019" label="开始日期" width="150">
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
        <el-table-column prop="sfaa020" label="完成日期" width="150">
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
        <!-- 已发料套数(sfaa049)：按需求隐藏；需要时把下面这行放开即可
        <el-table-column prop="sfaa049" label="已发料套数" width="100" align="right" /> -->
        <el-table-column prop="sfaa050" label="入库数量" width="100" align="right" />
        <el-table-column prop="sfaastus" label="状态码" width="80" align="center" :formatter="formatStatus" />
        <el-table-column prop="upph" label="UPPH" width="80" align="right" />
        <!-- 动态日期列：每行根据自身预计开工~预计完工展开为多列，文本框可编辑（蓝色背景） -->
        <!-- 默认不渲染（showDateChart=false → dateColumnsToShow 为空），点「加载日期图」才展开，避免初始加载大量单元格 -->
        <el-table-column
          v-for="date in dateColumnsToShow"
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
        <div v-if="!embedded && !middleCollapsed && !rightCollapsed" class="splitter" @mousedown="startDrag"></div>
        <div v-show="embedded || !rightCollapsed" class="right-panel" @contextmenu="onTableContextMenu">
          <el-table
            v-if="renderTable"
            ref="rightTableRef"
            class="center-body-table"
            :data="pagedRightList"
            border
            :height="rightTableHeight"
            scrollbar-always-on
            :row-class-name="rightRowClassName"
            v-loading="rightLoading"
            @row-click="onRightCurrentChange"
            @row-contextmenu="onRowContextMenu"
            @header-dragend="onRightHeaderResize"
            @selection-change="onRightSelectionChange">
            <el-table-column type="selection" width="26" align="center" />
            <el-table-column
              v-for="col in visibleRightCols"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              :width="col.width"
              :min-width="col.minWidth"
              :align="col.align || 'left'"
              :fixed="col.fixed"
              :formatter="col.formatter"
              :show-overflow-tooltip="col.overflow"
              :class-name="col.cellClass"
            >
              <template #header>
                <!-- 2026-12-01 与物料请购追踪主表一致：表头只露出右下角一个白色三角，点开后排序+值勾选 -->
                <span class="hdr-inner" @contextmenu.prevent.stop="openRightColMenu($event)">
                  <span class="hdr-label">
                    <!-- 保留 col-th-label 供原有列头拖拽识别，hdr-label-text/data-colkey 避免同名列串列 -->
                    <span class="hdr-label-text col-th-label" :data-colkey="col.key">{{ col.label }}</span>
                  </span>
                  <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                    <template #reference>
                      <span
                        class="hdr-auto"
                        :class="{ 'is-active': hasRightFilterVal(rightFilters[col.key]) || rightSortState.prop === col.key }"
                        title="排序和筛选"
                      >▾</span>
                    </template>
                    <div class="hdr-auto-body">
                      <div class="hdr-auto-actions">
                        <!-- col.sortable === false 的列仍可筛选，只是禁用排序按钮 -->
                        <el-button link size="small" :disabled="col.sortable === false" @click="setRightSort(col.key, 'asc')">↑ 升序</el-button>
                        <el-button link size="small" :disabled="col.sortable === false" @click="setRightSort(col.key, 'desc')">↓ 降序</el-button>
                        <el-button link size="small" :disabled="col.sortable === false" @click="setRightSort(col.key, '')">取消排序</el-button>
                      </div>
                      <div class="hdr-auto-sep"></div>
                      <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                      <!-- 与物料请购追踪供应商列一致：多选下拉，选项为该列在当前全量数据中的去重值；filterable 便于值多时搜索 -->
                      <el-select
                        v-model="rightFilters[col.key].vals"
                        multiple
                        filterable
                        clearable
                        collapse-tags
                        collapse-tags-tooltip
                        size="small"
                        style="width:100%"
                        placeholder="选择筛选值(可多选)"
                      >
                        <el-option v-for="v in distinctRightValues(col.key)" :key="v" :label="v" :value="v" />
                      </el-select>
                      <div class="hdr-auto-foot">
                        <el-button size="small" text type="primary" @click="setAllRightValues(col.key, distinctRightValues(col.key), true)">全选</el-button>
                        <el-button size="small" @click="clearRightFilter(col.key)">清除筛选</el-button>
                      </div>
                    </div>
                  </el-popover>
                </span>
              </template>
              <template v-if="col.tpl" #default="{ row }">
                <span v-if="col.tpl === 'name'">{{ row.itemName || '' }}</span>
                <span v-else-if="col.tpl === 'spec'">{{ row.itemSpec || '' }}</span>
                <span v-else-if="col.tpl === 'num'">{{ fmtNum(row[col.key]) }}</span>
                <span v-else-if="col.tpl === 'woUnissued'">{{ fmtNum(woUnissued(row)) }}</span>
                <el-select
                  v-else-if="col.tpl === 'req'"
                  v-model="row.pmdocno"
                  filterable
                  clearable
                  size="small"
                  style="width: 100%"
                  placeholder="选择/输入请购单号"
                  :loading="row._reqLoading"
                  :disabled="isRowLocked(row)"
                  popper-class="req-select-popper"
                  @focus="ensureRequisitionOptions(row)"
                  @visible-change="(v) => { if (v) ensureRequisitionOptions(row) }"
                  @change="onRequisitionChange(row)"
                >
                  <el-option
                    v-for="opt in (row._reqOptions || [])"
                    :key="opt.pmdbdocno + '|' + opt.pmdbseq"
                    :label="opt.pmdbdocno + (opt.isdefault === 1 ? ' ★默认' : '')"
                    :value="opt.pmdbdocno"
                  >
                    <div class="req-opt">
                      <div class="req-opt-head">
                        <b>{{ opt.pmdbdocno }}</b>
                        <span v-if="opt.isdefault === 1" class="req-default">★默认</span>
                        <span class="req-opt-type">{{ opt.supplytype }}</span>
                      </div>
                      <div class="req-opt-grid">
                        <span>审核码：{{ opt.pmdastus }}</span>
                        <span>请购序号：{{ opt.pmdbseq }}</span>
                        <span>来源单号：{{ opt.来源单号 }}</span>
                        <span>来源序号：{{ opt.来源序号 }}</span>
                        <span>需求日期：{{ opt.pmdb030 }}</span>
                        <span>请购数量：{{ opt.pmdb006 }}</span>
                        <span>可排数量：{{ opt.可排数量 }}</span>
                        <span>请转采：{{ opt.pmdb046 }}</span>
                        <span>已收货：{{ opt.pmdp025 }}</span>
                        <span>已入库：{{ opt.pmdp026 }}</span>
                        <span>可供给：{{ opt.availqty }}</span>
                        <span>供需日期：{{ opt.supplydate }}</span>
                        <span>备注：{{ opt.pmdb050 }}</span>
                      </div>
                    </div>
                  </el-option>
                </el-select>
                <el-input-number
                  v-else-if="col.tpl === 'planqty'"
                  v-model="row.planqty"
                  :controls="false"
                  :min="0"
                  size="small"
                  style="width: 100%"
                  :disabled="isRowLocked(row)"
                />
                <el-date-picker
                  v-else-if="col.tpl === 'reqdate'"
                  v-model="row.reqdate"
                  type="date"
                  placeholder="选择日期"
                  value-format="YYYY-MM-DD"
                  size="small"
                  style="width: 100%"
                  :disabled="isRowLocked(row)"
                />
              </template>
            </el-table-column>
          </el-table>
          <!-- 右表分页条（2026-11-24 新增）：
            - 展示层：前端分页，与左表统一每页默认 50 行（可切 50/100/200/500）。数据仍全量在 scheduledList，
              只按页切片渲染，上千行右表不再整表渲染，行内 el-input/el-select 的重排开销随之消失；
            - 数据层：「加载更多」是查询回显的后端 keyset 续页（每批 1000 行），与展示分页相互独立——
              未点「加载更多」前 total 只统计已加载行，点一次追加一批后再分页显示。
            - 导出 EXCEL / 「项次」编号 / 保存仍基于全量 scheduledList，不受翻页影响。 -->
          <div ref="rightPagerRef" class="right-pager" style="display:flex;align-items:center;justify-content:flex-end;gap:8px;">
            <el-pagination
              v-model:current-page="rightPage.no"
              v-model:page-size="rightPage.size"
              :page-sizes="rightPageSizes"
              :total="sortedRightList.length"
              layout="total, sizes, prev, pager, next, jumper"
              background
              small />
            <el-button v-if="rightHasMore" size="small" :loading="loadMoreLoading" @click="loadNextPage">
              加载更多（后端还有更多，已加载 {{ scheduledList.length }} 行）
            </el-button>
          </div>
        </div>
        <!-- 折叠态：右侧窄条，点击展开 -->
        <div v-if="!embedded && rightCollapsed" class="collapsed-strip right" @click="toggleRight" title="展开物料计划">
          <el-icon><ArrowLeft /></el-icon>
          <span class="strip-text">物料计划</span>
        </div>
      </div>
    </el-card>

    <!-- 列头右键菜单：显示/隐藏列、冻结列 -->
    <TableColumnMenu
      :show="rightColMenu.show"
      :x="rightColMenu.x"
      :y="rightColMenu.y"
      :cols="rightCols"
      :visibility="rightColVisibility"
      :fixed="rightColFixed"
      @visible="applyRightColVisible"
      @all="setAllRightColVisible"
      @freeze="toggleRightColFixed"
      @freeze-side="setRightColFixedSide"
      @reset="resetRightColumns"
      @close="closeRightColMenu"
    />

    <!-- 右键菜单 -->
    <div
      v-if="!embedded && ctxMenu.visible"
      class="ctx-menu"
      :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
      @contextmenu.prevent
    >
      <div class="ctx-menu-item" @click="onCtxOrderDetail">显示订单展开详情</div>
      <div class="ctx-menu-item" @click="onCtxOrderSchedule">显示物料计划</div>
      <div class="ctx-menu-item" @click="onHideUnfinished">隐藏未出货订单</div>
      <div class="ctx-menu-item" @click="onShowUnfinished">显示未出货订单</div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Expand, Fold, ArrowLeft, ArrowRight, List, Share } from '@element-plus/icons-vue'
import { fetchBomTree, queryUnfinishedOrders, queryMaterialPlan, queryRequisitionByOrder, queryScheduleRequisition, saveMaterialPlan, searchItemDesc, queryItemIm, batchQueryItemInfo, queryItemBasicInfo, queryOrderUnscheduledQty, queryRequisitionSchedulableQty, queryStockByItems, queryLotControlKeywords, queryStockByItemOrders, queryRequisitionByItem, queryRequisitionByItems, queryWorkOrder, queryWorkOrderUnissuedBatch, WORK_ORDER_STATUS_MAP, TOKEN } from '../api/pendingOrders.js'
import { queryDept } from '../api/budget.js'
import { canFunc, MODULE, FUNC } from '../permission.js'
import TableColumnMenu from './TableColumnMenu.vue'
import { useTableColumns } from '../composables/useTableColumns.js'
import { useColumnFilters } from '../composables/useColumnFilters.js'

/** 嵌入模式：供「物料计划排程」页面复用本组件的右表（隐藏单头、未交订单表、BOM 表） */
const props = defineProps({
  embedded: { type: Boolean, default: false },
  /** 是否渲染右表 el-table。宿主页右表默认隐藏时传 false：
   *  上千行 el-table 在 display:none 容器里也会整表渲染并反复布局，是自动计算卡顿的主要来源之一 */
  renderTable: { type: Boolean, default: true }
})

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
  hidePhantom: true         // 不展示虚拟件（true → x_flag='N'，虚拟件的下阶上移到父级）
})

/** BOM 结构树数据 */
const bomTree = ref([])
const treeLoading = ref(false)
const expandAll = ref(true)
const treeMode = ref(true)        // true=树形目录，false=平铺
/** 日期图（动态日期列）是否加载：默认不渲染，点「加载日期图」才展开，降低初始加载开销 */
const showDateChart = ref(false)
const toggleDateChart = () => { showDateChart.value = !showDateChart.value }
/** 只展开采购件：勾选=向后端传 imaf013='1'（只返回采购件），并强制平铺；默认勾选 */
const onlyPurchase = ref(true)
const tableRef = ref(null)
const tableHeight = ref(300)
let treeSeq = 0

/** 右侧已物料计划（/querySfahuc 返回） */
const scheduledList = ref([])
const rightLoading = ref(false)
const rightTableRef = ref(null)
/** 右表分页条 DOM：表格高度测量时要给它预留 32px，否则分页条被 .right-panel 的 overflow:hidden 裁掉 */
const rightPagerRef = ref(null)
const rightTableHeight = ref(300)
/** 命中排程的 订单号||订单序号 集合，用于左侧高亮 */
const scheduledKeys = ref(new Set())

/** 未出货订单明细表（最左侧 /queryUnfinishedOrders） */
const unfinishedList = ref([])
const unfinishedLoading = ref(false)
const unfinishedTableRef = ref(null)
const unfinishedTableHeight = ref(300)
/** 最左侧面板宽度像素值 */
const unfinishedWidth = ref(420)
const draggingUnfinished = ref(false)
/** 当前在左侧未出货订单表选中的订单（仅用于查询与保存后回查，不回填到单头） */
const selectedOrderNo = ref('')
const selectedOrderSeq = ref('')

/** 左右面板可拖动分隔条：左侧宽度像素值 + 容器 ref */
const leftWidth = ref(700)
const tablesWrapRef = ref(null)
const dragging = ref(false)
/** 用户是否手动拖过 中间/右表 分隔条：拖过则展开右表时保留其调好的宽度 */
let leftWidthDragged = false

/** 三表折叠：用 v-show 而非 v-if，表格实例始终挂载，保证三表联动、选中态、高度测量不受影响。
 *  默认只显示中间 BOM 工单表，左右两侧折叠为窄条 */
const unfinishedCollapsed = ref(true)
const middleCollapsed = ref(false)
const rightCollapsed = ref(true)
/** 中间 BOM 表宽度策略：
 *  - 右表可见：固定宽度 leftWidth，右表 flex:1 吸收剩余 → 拖分隔条可精确调整两表边界
 *  - 右表隐藏：铺满全部剩余空间 */
const leftPanelStyle = computed(() => {
  if (!rightCollapsed.value) return { width: leftWidth.value + 'px' }
  return { flex: '1 1 0%', width: 'auto' }
})
const toggleUnfinished = () => { unfinishedCollapsed.value = !unfinishedCollapsed.value }
const toggleMiddle = () => { middleCollapsed.value = !middleCollapsed.value }
/** 展开右表：首次给中间 2/3、右表 1/3；用户拖过分隔条则保留其拖好的宽度 */
const toggleRight = () => {
  if (rightCollapsed.value) {
    const wrap = tablesWrapRef.value
    if (wrap) {
      const leftUsed = unfinishedCollapsed.value ? 26 : unfinishedWidth.value
      const leftSplit = unfinishedCollapsed.value ? 0 : 6
      const avail = Math.max(0, wrap.clientWidth - leftUsed - leftSplit - 6)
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
})

/** 测量左右两个 table 容器高度，绑定给 el-table 的 height，
 *  这样横向滚动条固定在可视区底部、竖向滚动时也能横向滚动 */
let ro = null
const measureTableHeight = () => {
  // 面板折叠(display:none)时容器 clientHeight 为 0，此时沿用上一次高度，
  // 避免展开瞬间表格塌陷（展开后 ResizeObserver 会再次触发并恢复正确高度）
  const apply = (targetRef, el, reserved = 0) => {
    if (!el || !el.parentElement) return
    const h = el.parentElement.clientHeight
    if (h > 0) targetRef.value = Math.max(0, h - reserved)
  }
  apply(tableHeight, tableRef.value?.$el)
  // 右表下方常驻分页条（.right-pager 固定 32px）：表格高度必须扣掉它，
  // 否则表格占满 .right-panel 后分页条落在容器外，被 overflow:hidden 裁掉，用户完全看不到分页。
  apply(rightTableHeight, rightTableRef.value?.$el, rightPagerRef.value ? 32 : 0)
  apply(unfinishedTableHeight, unfinishedTableRef.value?.$el)
}
/** 右表从隐藏切到显示时 el-table 才真正挂载：重新测量高度并监听容器尺寸 */
watch(() => props.renderTable, async (v) => {
  if (!v) return
  await nextTick()
  measureTableHeight()
  const p = rightTableRef.value?.$el?.parentElement
  if (ro && p) { try { ro.observe(p) } catch (e) { /* 忽略 */ } }
})
/** 中间 BOM 表允许拖到的最大宽度：容器剩余空间。
 *  不再为右表保留最小宽度，向右可一直拖到底（右表随之收窄） */
const maxLeftWidth = () => {
  const wrap = tablesWrapRef.value
  if (!wrap) return leftWidth.value
  const leftUsed = unfinishedCollapsed.value ? 26 : unfinishedWidth.value
  const leftSplit = unfinishedCollapsed.value ? 0 : 6
  return Math.max(0, wrap.clientWidth - 6 - leftUsed - leftSplit)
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

/** 首次加载：左明细表直接设为最大宽度 */
const initLeftWidth = () => {
  leftWidth.value = maxLeftWidth()
}

onMounted(async () => {
  await nextTick()
  // 嵌入模式下右表（物料计划）必须常显：原页面默认是折叠的
  if (props.embedded) rightCollapsed.value = false
  // 预加载 imaduc_t 品名关键字：查询回显的行不经过 fillStockQty，但 computeAvailability
  // 仍需按「品名是否专单专用」分组，页面刷新后直接重算齐套时才不会降级成按品号共享库存。
  // fire-and-forget：失败时 ensureLotControlKeywords 会缓存空列表，自动降级，不阻断页面加载。
  ensureLotControlKeywords()
  initLeftWidth()
  measureTableHeight()
  ro = new ResizeObserver(() => measureTableHeight())
  const leftParent = tableRef.value?.$el?.parentElement
  const rightParent = rightTableRef.value?.$el?.parentElement
  const unfParent = unfinishedTableRef.value?.$el?.parentElement
  if (leftParent) ro.observe(leftParent)
  if (rightParent) ro.observe(rightParent)
  if (unfParent) ro.observe(unfParent)
  // 右键菜单：点击别处 / 滚动 / Esc 均关闭
  document.addEventListener('click', closeCtxMenu)
  window.addEventListener('scroll', closeCtxMenu, true)
  document.addEventListener('keydown', onEscClose)
})
onBeforeUnmount(() => {
  if (ro) ro.disconnect()
  document.removeEventListener('click', closeCtxMenu)
  window.removeEventListener('scroll', closeCtxMenu, true)
  document.removeEventListener('keydown', onEscClose)
})

/** 工单状态码 sfaastus → 中文；未匹配时原样返回 */
const mapWorkOrderStatus = (sfaastus) => {
  const code = (sfaastus ?? '').toString().trim()
  if (!code) return ''
  return WORK_ORDER_STATUS_MAP[code] ?? code
}

/** 品号 → UPPH 缓存，避免重复请求 */
const upphCache = {}
/** 按品号调 queryItemBasicInfo 取 UPPH */
const fillUpph = async (rows) => {
  const targets = rows.filter(r => r.itemNo && r.upph === undefined)
  if (targets.length === 0) return
  // 去重：同一品号只查一次
  const itemNos = [...new Set(targets.map(r => r.itemNo))]
  await Promise.all(itemNos.map(async (imae001) => {
    if (upphCache[imae001] !== undefined) return
    try {
      const res = await queryItemBasicInfo(imae001)
      const rec = res.data?.data?.[0] ?? {}
      upphCache[imae001] = rec.UPPH ?? rec.upph ?? ''
    } catch (e) {
      upphCache[imae001] = ''
    }
  }))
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

/** 是否关联请购单 sfakuc020：Y=展开时原本已关联真实请购单 / N=未关联或系统自动补（库存、请购单、兜底）/ 空=非采购件 */
const formatLinked = (row, column, cellValue) => {
  if (!cellValue) return ''
  return cellValue === 'Y' ? '是(Y)' : '否(N)'
}
/** 是否采购件（仅 imaf013='1' 可勾选/可加入右表；其余补货策略只读） */
const isPurchase = (row) => String(row?.imaf013 ?? '') === '1'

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

/** 动态日期列的可见集合：仅当「加载日期图」开关打开时才返回 bomDateColumns，否则返回空（不渲染） */
const dateColumnsToShow = computed(() => (showDateChart.value ? bomDateColumns.value : []))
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
 *  匹配条件：订单号 + 订单序号 + 品号（左侧树形目录品号 == 右侧 sfahuc002）
 *  scheduledKeys 已扩展成 6 段（末尾带请购单号/请购序号/工单号），左侧 BOM 行只有前 3 段，
 *  因此改为「前缀 + '||'」匹配任一已排程行；精确 has(3段) 会因键位数不一致而永远命中不了。 */
const isScheduledRow = (row) => {
  const prefix = `${row?.['订单号'] ?? ''}||${row?.['订单序号'] ?? ''}||${row?.itemNo ?? ''}||`
  for (const k of scheduledKeys.value) {
    if (k.startsWith(prefix)) return true
  }
  return false
}
/** 品号列（BOM 行）：queryOrderBom 返回的 ddkpsj（订单可排数量）<= 0 表示已排完 → 单元格变浅蓝 */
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
/** 嵌入「物料计划排程」时左侧点选的工单号：右表同工单物料行浅蓝高亮 */
const highlightWorkOrderNo = ref('')
/** 左表点选工单后，右表只展示该工单拆分出来的物料行（空 = 展示全部） */
const filterWorkOrderNo = ref('')
const displayRightList = computed(() => {
  const no = filterWorkOrderNo.value
  if (!no) return scheduledList.value
  return scheduledList.value.filter(r => String(r?.sfaadocno ?? '').trim() === no)
})
const bomRowItemNo = (row) => row?.itemNo || (row?.level === 1 ? row?.bmba001 : row?.bmba003) || ''
const onBomCurrentChange = (currentRow) => {
  currentBomItemNo.value = currentRow ? bomRowItemNo(currentRow) : ''
}

/** 审核码 sfakucstus='Y' 的行只读：禁用编辑控件，且不允许被移除 */
const isRowLocked = (row) => String(row?.sfakucstus ?? '').trim() === 'Y'

/** 右侧明细表：品号与中间表当前选中行品号相同的行 → 浅蓝背景；
 *  订单可排数量为 0 → 字体变淡；未排完（>0）→ 字体加深 */
const rightRowClassName = ({ row }) => {
  const cls = []
  // 鼠标单击选中的唯一行 → 灰色背景（同时只会有一行命中，其余行保持原背景）
  if (row && row === currentRightRow.value) cls.push('right-current-row')
  if (currentBomItemNo.value && row?.sfahuc002 === currentBomItemNo.value) cls.push('right-hit-row')
  // 仅展示某工单时整表都是该工单，不再叠加浅蓝；全部展示时保留高亮
  if (!filterWorkOrderNo.value && highlightWorkOrderNo.value && String(row?.sfaadocno ?? '').trim() === highlightWorkOrderNo.value) cls.push('right-wo-row')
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

/** 在"树形目录"与"平铺"之间切换 */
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
  if (!isPurchase(row)) return  // 非采购件只读，不可勾选
  const s = new Set(leftCheckedIds.value)
  if (val) s.add(row.id)
  else s.delete(row.id)
  syncLeftChecked(s)
}
const onToggleAllLeft = (val) => {
  const s = new Set()
  // 全选仅选中采购件（其余补货策略只读）
  if (val) for (const r of flattenBom(bomTree.value)) if (isPurchase(r)) s.add(r.id)
  syncLeftChecked(s)
}
const onRightSelectionChange = (rows) => {
  rightSelectedRows.value = rows
}

/** 右表当前鼠标单击的行（唯一）：只有它为灰色背景，其余行保持原色 */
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
  const qty = info.kpsl ?? info.sfaa012 ?? '' // 可排数量优先
  row.sfahuc009 = qty   // 工单数量（显示列）
  row.sfahuc003 = qty   // 工单数量（保存字段）
  // 选择工单后：排程数量默认取该工单的"可排数量"
  row.sfahuc016 = info.kpsl ?? info.sfaa012 ?? ''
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

/** 品号 -> { name: 品名, spec: 规格, imaf013: 补货策略 } 缓存（按品号只查一次） */
const itemNameCache = ref({})
/**
 * 为右表某行补 品名 + 规格 + 补货策略(imaf013)：
 * 优先用缓存，否则按品号调 /searchItemDesc（品名规格）与 /queryItemIm（补货策略）。
 * 注：保存后重载走 queryMaterialPlan 取主档字段不可靠（品号 CHAR 补空格对不上），
 *    故这里按品号兜底补全，与 BOM 树数据源一致，最稳妥。已存在的值不覆盖。
 */
const ensureItemName = async (row) => {
  if (!row) return
  // 品号：重载行(queryMaterialPlan)与新增行(onMoveToRight)均为 itemno；sfahuc002 仅作兼容兜底
  const itemNo = String(row.itemno ?? row.sfahuc002 ?? '').trim()
  if (!itemNo) return
  const cached = itemNameCache.value[itemNo]
  // 品名+规格都齐则跳过；缓存命中则直接补齐缺失项
  if (cached && (row.itemName || cached.name) && (row.itemSpec || cached.spec)) return
  if (cached) {
    if (!row.itemName && cached.name) row.itemName = cached.name
    if (!row.itemSpec && cached.spec) row.itemSpec = cached.spec
    return
  }
  try {
    // 关联 imaal_t：imaal001 料号、imaal002 语系固定中文、返回 imaal003 品名 / imaal004 规格
    const res = await searchItemDesc({ imaal001: itemNo, imaal002: 'zh_CN' })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    const rec = Array.isArray(list) && list.length ? list[0] : null
    const name = rec?.imaal003 ?? ''
    const spec = rec?.imaal004 ?? ''
    itemNameCache.value = { ...itemNameCache.value, [itemNo]: { ...(itemNameCache.value[itemNo] || {}), name, spec } }
    if (!row.itemName) row.itemName = name
    if (!row.itemSpec) row.itemSpec = spec
  } catch (e) {
    // 查询失败留空，不影响主流程
  }
}

/**
 * 补货策略填充：按品号并发调 /queryItemIm（关联 imaf_t 取 imaf013），结果按品号缓存，逐行补 imaf013。
 * 与品名/规格解耦，独立保证「补货策略」列始终有值（展开来源已带 imaf013 则不重复查）。
 * 已带 imaf013 或缓存已命中者跳过；失败留空，下次进入重试。
 */
const fillMakeType = async (rows = []) => {
  const list = Array.isArray(rows) ? rows : []
  if (!list.length) return
  const CONCURRENCY = 10
  const need = []
  for (const r of list) {
    const itemNo = String(r.itemno ?? r.sfahuc002 ?? '').trim()
    if (!itemNo) continue
    if (!r.imaf013 && !(itemNameCache.value[itemNo] && itemNameCache.value[itemNo].imaf013)) {
      if (!need.includes(itemNo)) need.push(itemNo)
    }
  }
  for (let i = 0; i < need.length; i += CONCURRENCY) {
    await Promise.all(need.slice(i, i + CONCURRENCY).map(async (itemNo) => {
      try {
        const im = await queryItemIm({ ent: form.enterpriseCode || '60', site: form.site || 'NBYL', item: itemNo })
        const v = im.data?.imaf013 ?? ''
        if (v) itemNameCache.value = { ...itemNameCache.value, [itemNo]: { ...(itemNameCache.value[itemNo] || {}), imaf013: v } }
      } catch (e) { /* 留空，不影响主流程 */ }
    }))
  }
  for (const r of list) {
    if (r.imaf013) continue
    const itemNo = String(r.itemno ?? r.sfahuc002 ?? '').trim()
    const c = itemNameCache.value[itemNo]
    if (c && c.imaf013) r.imaf013 = c.imaf013
  }
}

/**
 * 自动计算专用：按品号列表一次取回 品名/规格/补货策略，替代逐品号 ensureItemName + fillMakeType。
 * 只请求确实缺失的品号，结果写入 itemNameCache 后由调用方逐行填充。
 */
const ensureItemInfoBatch = async (rows, onProgress = null) => {
  const seen = new Set()
  const need = []
  for (const r of rows) {
    const itemNo = String(r.itemno ?? r.sfahuc002 ?? '').trim()
    if (!itemNo || seen.has(itemNo)) continue
    const c = itemNameCache.value[itemNo]
    if (c && (r.itemName || c.name) && (r.itemSpec || c.spec) && (r.imaf013 || c.imaf013)) continue
    seen.add(itemNo)
    need.push(itemNo)
  }
  if (!need.length) {
    if (onProgress) await onProgress({ done: rows.length, total: rows.length })
    return
  }
  const BATCH = 500
  for (let i = 0; i < need.length; i += BATCH) {
    const res = await batchQueryItemInfo({
      ent: form.enterpriseCode || '60', site: form.site || 'NBYL', lang: 'zh_CN',
      items: need.slice(i, i + BATCH)
    })
    const cache = { ...itemNameCache.value }
    for (const info of (res.data?.list ?? [])) {
      const it = String(info.itemno ?? '').trim()
      if (!it) continue
      cache[it] = { ...(cache[it] || {}), name: info.name ?? '', spec: info.spec ?? '', imaf013: info.imaf013 ?? '' }
    }
    itemNameCache.value = cache
    if (onProgress) await onProgress({ done: Math.min(i + BATCH, need.length), total: need.length })
  }
}

/**
 * 采购件未关联请购单的自动匹配（A→B→C→D→兜底）：
 *   A：库存可供应量(availQty/sfakuc017) >= 工单未领数量 → 请购单号填「库存」、序号 0，sfakuc020='N'
 *   B：候选请购单「可供给数量 >= 未领量」且「来源单号为空」且「需求日期 <= 开工日期」→ 取该请购单，sfakuc020='N'
 *   C：候选「可供给数量 >= 未领量」且「需求日期 <= 开工日期」→ 取该请购单，sfakuc020='N'
 *   D：候选「可供给数量 >= 未领量」→ 取该请购单，sfakuc020='N'
 *   兜底：请购单号填「无对应请购单」、序号 0，sfakuc020='N'
 * sfakuc020 语义：「展开时原本是否关联请购单」。A/B/C/D/兜底都是系统自动补的，一律 N；
 * 只有展开时就带真实请购单的采购件标 Y（故 B/C/D 补到真实请购单号也不改判为 Y）。
 * 候选请购单按品号批量查 /queryRequisitionByItems（接口已带「可排数量」，无需二次查询）；
 * 同品号多行共享候选时贪心扣减（remain 递减），避免超分。已带真实请购单的采购件直接标 Y。
 * 调用前会重算库存可供应量（computeAvailability）以保证 tier A 数据准确。返回各工单最小成套数（供回写）。
 */
const assignUnmatchedRequisitions = async ({ force = true, rows: rowArg = null } = {}) => {
  const rows = rowArg ?? scheduledList.value
  // 统计：未关联行数 / A 档库存 / B~D 档真实请购单 / 兜底
  const stat = { total: 0, stock: 0, byReq: 0, fallback: 0, forced: force }
  if (!rows.length) return stat
  const toYMD = (v) => String(v ?? '').slice(0, 10)
  // 标示 sfakuc020：只有「展开时原本就带真实请购单」的采购件 = Y；
  // A/B/C/D/兜底这些系统自动补的（哪怕补的是真实请购单号）一律 = N；非采购件清空。
  // 这步与「是否强制处理」无关，始终执行，保证右表该列永远有值。
  // 注意重入：B/C/D 补完后行上已有真实单号，再次执行本函数（如手动「>」）或查询回显时，
  // 不能因为 pmdocno 是真实单号就改判回 Y，故用 _autoFilledReq 标记 + 回显值保留来锁定。
  for (const r of rows) {
    const isPurchase = String(r.imaf013 ?? '').trim() === '1'
    if (!isPurchase) { r.sfakuc020 = ''; continue }
    if (r._autoFilledReq) { r.sfakuc020 = 'N'; continue }             // 本会话自动补过 → N
    if (r._origin && (r.sfakuc020 === 'Y' || r.sfakuc020 === 'N')) continue  // 库里回显的 Y/N 为准
    const pm = String(r.pmdocno ?? '').trim()
    r.sfakuc020 = (pm && pm !== '库存' && pm !== '无对应请购单') ? 'Y' : 'N'
  }
  if (!force) return stat    // 未勾选「强制处理」：只标示 Y/N，不改写请购单号/序号
  const unmatched = rows.filter(r => {
    const isPurchase = String(r.imaf013 ?? '').trim() === '1'
    return isPurchase && !String(r.pmdocno ?? '').trim()
  })
  stat.total = unmatched.length
  if (!unmatched.length) return stat
  computeAvailability()   // 仅 A 档需要：确保 availQty/kitQty 已算（只标示 Y/N 时无需全量遍历）
  // 按品号收集候选请购单（含来源单号/需求日期）+ 批量可供给数量
  const itemSet = [...new Set(unmatched.map(r => String(r.itemno ?? '').trim()).filter(Boolean))]
  const candByItem = new Map(itemSet.map(it => [it, []]))
  // 【性能】原来按品号逐个请求（每品号一条 SQL，100 个品号约 60s）。
  // 改为按品号列表批量查询：后端 pmdb004 IN (...)，返回后前端按品号分组。
  const ITEM_BATCH = 300
  for (let ci = 0; ci < itemSet.length; ci += ITEM_BATCH) {
    const batchItems = itemSet.slice(ci, ci + ITEM_BATCH)
    try {
      const res = await queryRequisitionByItems({
        ent: form.enterpriseCode || '60', site: form.site || 'NBYL', items: batchItems
      })
      const arr = res.data?.data ?? res.data?.list ?? []
      for (const c of (Array.isArray(arr) ? arr : [])) {
        const item = String(c.pmdb004 ?? c.itemno ?? '').trim()
        if (!candByItem.has(item)) continue
        // 后端返回字段：pmdbdocno(请购单号)/pmdbseq(请购序号)/pmdb030(需求日期)/来源单号，行内已按日期排序
        candByItem.get(item).push({
          pmdocno: c.pmdbdocno ?? c.pmdocno ?? '',
          pmseq: c.pmdbseq ?? c.pmseq ?? '',
          sourceno: c['来源单号'] ?? c.sourceno ?? '',
          reqdate: toYMD(c.pmdb030 ?? c.reqdate),
          // 「可排数量」由后端算出（pmdb006 - 已排 SUM），与单条接口口径一致
          schedulable: Number(c['可排数量'] ?? c.reqSchedulableQty ?? 0) || 0
        })
      }
    } catch (e) { /* 该批品号按无候选处理 */ }
  }
  // 贪心分配：同 (品号+请购单+序号) 的可供给数量在多行间递减
  const remain = new Map()
  for (const r of unmatched) {
    const item = String(r.itemno ?? '').trim()
    const unissued = Number(woUnissued(r)) || 0
    const avail = Number(r.availQty ?? '') || 0
    const workStart = toYMD(r.sfaa019)
    if (avail >= unissued) {            // A 档：库存可供应量足够
      r.pmdocno = '库存'; r.pmseq = '0'; r.sfakuc020 = 'N'; r._autoFilledReq = true; stat.stock++; continue
    }
    const cands = (candByItem.get(item) || []).map(c => {
      const key = `${c.pmdocno}||${c.pmseq}||${item}`
      const rem = remain.has(key) ? remain.get(key) : c.schedulable
      return { ...c, key, rem: rem ?? 0 }
    }).filter(c => c.rem >= unissued)
    cands.sort((a, b) => b.rem - a.rem)   // 优先用余量大的候选
    let chosen = cands.find(c => !String(c.sourceno).trim() && c.reqdate && c.reqdate <= workStart)   // B
    if (!chosen) chosen = cands.find(c => c.reqdate && c.reqdate <= workStart)                          // C
    if (!chosen) chosen = cands[0]                                                                     // D
    if (chosen) {                       // B / C / D 档：虽补到真实请购单号，但属自动补，sfakuc020 仍取 N
      r.pmdocno = chosen.pmdocno; r.pmseq = chosen.pmseq; r.sfakuc020 = 'N'; r._autoFilledReq = true
      stat.byReq++
      remain.set(chosen.key, (remain.has(chosen.key) ? remain.get(chosen.key) : chosen.schedulable) - unissued)
    } else {                            // 兜底
      r.pmdocno = '无对应请购单'; r.pmseq = '0'; r.sfakuc020 = 'N'; r._autoFilledReq = true
      stat.fallback++
    }
  }
  return stat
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

/**
 * 2026-12-06 库存类伪工单统一判断：「库存」与「可供应库存」在 sfaa_t 都没有工单主档，
 * 不参与 BOM 展开/工单主档回查/按工单号刷新；齐套计算都走「库存行」专用公式。
 * 集中判断避免只在齐套计算处放行、其它回查路径仍把可供应库存当真实工单（查不到数据或算错）。
 */
const STOCK_WORK_ORDERS = new Set(['库存', '可供应库存'])
const isStockWorkOrder = (wo) => STOCK_WORK_ORDERS.has(String(wo ?? '').trim())

/**
 * 工单未领量 = 工单总应发量(sfba013) - 工单已发料量(sfba016)，保存时写入 sfakuc014。
 * 保存重载后 sfba016 不在库中，改用库里已存的值(unissuedQty ← sfakuc014)回显。
 */
const woUnissued = (row) => {
  const issued = row?.sfba016
  if (issued !== '' && issued !== null && issued !== undefined) {
    const total = Number(row?.orderqty)
    const used = Number(issued)
    if (!isNaN(total) && !isNaN(used)) return total - used
  }
  const saved = row?.unissuedQty ?? row?.unissuedqty
  return saved === '' || saved === null || saved === undefined ? '' : saved
}
/** 转数字，无法转换时返回 null */
const toNumOrNull = (v) => {
  if (v === '' || v === null || v === undefined) return null
  const n = Number(v)
  return isNaN(n) ? null : n
}

/** 订单可排数量 = 订单需求量 - 已排数量；结果为负时按 0 显示 */
const calcOrderSchedulableQty = (needQty, doneQty) => {
  if (needQty === null) return ''
  const v = needQty - (doneQty ?? 0)
  return v < 0 ? 0 : v
}

/** 为右表某行加载工单下拉选项：
 *  调 /querySchedulableWorkOrders，sfaa010 = 该行品号(sfahuc002)，sfaastus 默认 M,F,N,C */
const ensureWorkOrderOptions = async (row) => {
  if (!row) return
  if (row._woLocked) return // 关联带回工单号的行只读，无需加载下拉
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
    // 绑定工单下拉框：仅允许 sfaastus in ('F','N') 两种状态（关联仍用 'M,F,N,C'）
    sfaastus: 'F,N'
  }
  row._woLoading = true
  setReqJson('querySchedulableWorkOrders', reqBody)
  try {
    const res = await fetchSchedulableWorkOrders(reqBody)
    const master = res.data?.master ?? res.data?.data ?? []
    row._woOptions = Array.isArray(master) ? master : []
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
 * 为右表「请购单号」列加载下拉选项：
 * 调 /queryScheduleRequisition，按 需求品号(itemno) + 来源单号(orderno) + 来源序号(orderseq) 取供需平衡默认请购单/库存。
 * 选项已按 Part3 规则置顶（isdefault=1 在前），每个 row 仅拉取一次。
 */
const ensureRequisitionOptions = async (row) => {
  if (!row) return
  if (Array.isArray(row._reqOptions) && row._reqOptions.length) return
  if (row._reqLoading) return
  const itemNo = row.itemno ?? ''
  if (!itemNo) { row._reqOptions = []; return }
  const reqBody = {
    token: TOKEN,
    ent: form.enterpriseCode || '60',
    site: form.site || 'NBYL',
    itemno: itemNo,
    sourceorderno: row.orderno ?? '',
    sourceorderseq: row.orderseq ?? ''
  }
  row._reqLoading = true
  try {
    const res = await queryScheduleRequisition(reqBody)
    const data = res.data?.data ?? res.data?.list ?? []
    row._reqOptions = Array.isArray(data) ? data : []
  } catch (e) {
    row._reqOptions = []
  } finally {
    row._reqLoading = false
  }
}

/** 选中请购单号后回填：请购序号 / 需求日期 / 已收货数量 / 请购单数量；库存类型则请购单号填入"库存" */
const onRequisitionChange = (row) => {
  const info = (row._reqOptions || []).find((o) => o.pmdbdocno === row.pmdocno)
  if (!info) return
  // 后端对库存行已把 pmdbdocno 置为 '库存'，其余行为真实请购单号
  row.pmdocno = info.pmdbdocno ?? ''
  row.pmseq   = info.pmdbseq ?? ''
  row.reqdate = info.pmdb030 ?? ''
  // 库存供应无请购单需求日期（pmdb030 为空）：需求日期取本行「开工日期」(sfaa019)，
  // 统一截成 YYYY-MM-DD 以匹配右表 el-date-picker 的 value-format
  if (info.supplytype === '库存' || info.pmdbdocno === '库存') {
    row.reqdate = toDateStr(row.sfaa019)
  }
  row.recvqty = info.pmdp025 ?? ''
  // 请购单数量（pmdbqty）：库存时取后端写入的「当时实际库存」SUM(inag008)，即 pmdb006/stockqty；
  // 其余取请购单需求数量 pmdb006。
  // 注意 info.availqty 是计划档 psph026「可供给数量」，与实际库存是两回事，库存行不再用它填请购单数量
  row.pmdbqty = info.stockqty ?? info.pmdb006 ?? ''
  // 可排数量：库存类型无此值则保留原排程数量/留空；请购单类型回填到 排程数量 与 请购单可排余量
  const kp = info.可排数量
  if (kp !== undefined && kp !== null && kp !== '') {
    const kpNum = Number(kp) || 0
    const orderQtyNum = Number(row.orderqty) || 0
    // 规则：可排数量 > 订单需求量 时，排程数量上限取订单需求量，避免超排
    row.planqty = (orderQtyNum > 0 && kpNum > orderQtyNum) ? row.orderqty : kp
    row.reqRemainQty = kp
  } else {
    row.reqRemainQty = ''
  }
}

const renumberRight = () => {
  scheduledList.value.forEach((r, i) => { r['项次'] = i + 1 })
}

/**
 * 左侧勾选的 BOM 行 -> 加入右侧物料计划（前端新增行，保存时落库）。
 * 新增行按 订单号||订单序号||品号 去重；排程数量默认=订单需求量，可在右表编辑。
 */
const onMoveToRight = async () => {
  if (!leftSelectedRows.value.length) {
    ElMessage.warning('请先在左侧 BOM 表勾选要加入物料计划的行')
    return
  }
  const ent = form.enterpriseCode || '60'
  const site = form.site || 'NBYL'
  const newKeys = new Set(scheduledKeys.value)
  let addedCount = 0
  let skippedCount = 0
  const orderNo = selectedOrderNo.value
  const orderSeq = selectedOrderSeq.value

  // 阶段1：整理待处理行（仅采购件），并按品号去重——同一品号被多次勾选时只查一次请购单
  const pending = []
  for (const row of leftSelectedRows.value) {
    if (!isPurchase(row)) { skippedCount++; continue }  // 仅采购件可加入右表，其余只读
    const itemNo = row.itemNo || (row.level === 1 ? row.bmba001 : row.bmba003) || ''
    if (!itemNo) continue
    pending.push({ row, itemNo, orderQty: row['订单需求用量'] ?? '' })
  }
  const uniqItemNos = [...new Set(pending.map((p) => p.itemNo))]

  // 阶段2：并发拉取请购数据
  // 【性能】原来是「每行 await 一次」的串行循环：N 行 = N 次串行往返（实测 ~43ms/次，50 行约 2.2s）。
  // 改为分批并发（每批 CONCURRENCY 个，避免一次点击打出上百并发打爆服务端），总耗时约为「批数 × 单次耗时」。
  const reqMap = new Map()   // 品号 -> 请购单行数组
  const CONCURRENCY = 10
  const fetchReq = async (itemNo) => {
    try {
      const res = await queryRequisitionByOrder({ ent, site, orderno: orderNo, orderseq: orderSeq, itemno: itemNo })
      reqMap.set(itemNo, res.data?.data ?? res.data?.list ?? [])
    } catch (err) {
      reqMap.set(itemNo, [])   // 单个品号失败不影响其余行
    }
  }
  for (let i = 0; i < uniqItemNos.length; i += CONCURRENCY) {
    await Promise.all(uniqItemNos.slice(i, i + CONCURRENCY).map(fetchReq))
  }

  // 阶段3：按原勾选顺序回填右表（结果与原来串行时完全一致）
  for (const { row, itemNo, orderQty } of pending) {
    const reqRows = reqMap.get(itemNo) || []
    const makeRow = (pmdocno, pmseq, reqdate, reqqty, recvqty) => ({
      orderno: orderNo,
      orderseq: orderSeq,
      // 以下 3 列从中间表(BOM 行)同步带出：
      //   工单号   = sfaadocno（采购件为继承的最近非采购上阶工单号）
      //   开工日期 = sfaa019（继承的上阶工单预计开工）
      //   完工日期 = sfaa020（继承的上阶工单预计完工）
      sfaadocno: row.sfaadocno ?? '',
      sfaa019: row.sfaa019 ?? '',
      sfaa020: row.sfaa020 ?? '',
      sfbaseq: row.sfbaseq ?? '',
      imaf013: row.imaf013 ?? '',   // 中间表行已带补货策略，直接透传
      itemno: itemNo,
      orderqty: orderQty,
      itemName: row.imaal003 ?? '',
      itemSpec: row.imaal004 ?? '',
      pmdocno,
      pmseq,
      planqty: orderQty,   // 排程数量默认=订单需求量，可在右表编辑
      reqdate: reqdate ?? '',
      pmdbqty: reqqty ?? '',    // 请购单数量（需求数量）
      recvqty: recvqty ?? '',    // 已收货数量
      _isNew: true,
      _origin: null
    })
    if (Array.isArray(reqRows) && reqRows.length) {
      for (const req of reqRows) {
        const pmdocno = req.pmdocno ?? ''
        const pmseq = req.pmseq ?? ''
        const key = `${orderNo}||${orderSeq}||${itemNo}||${pmdocno}||${pmseq}||${woKeyOf(row)}`
        if (newKeys.has(key)) continue
        scheduledList.value.push(makeRow(pmdocno, pmseq, req.reqdate, req.reqqty, req.recvqty))
        newKeys.add(key)
        addedCount++
      }
    } else {
      // 无对应请购单：仍加入一行空请购信息，便于手工填写
      const key = `${orderNo}||${orderSeq}||${itemNo}||''||''||${woKeyOf(row)}`
      if (newKeys.has(key)) continue
      scheduledList.value.push(makeRow('', '', '', '', ''))
      newKeys.add(key)
      addedCount++
    }
  }
  scheduledKeys.value = newKeys
  renumberRight()
  leftCheckedIds.value = new Set()
  // 新增行后随订单号联动补「订单未排量」，并随请购单联动补「请购可排余量」
  await fillOrderUnscheduledQty()
  await fillReqSchedulableQty()
  if (addedCount) {
    const tip = skippedCount ? `（已跳过 ${skippedCount} 行非采购件，仅采购件可加入）` : ''
    ElMessage.success(`已加入 ${addedCount} 行到物料计划${tip}`)
  } else if (skippedCount) {
    ElMessage.warning(`仅采购件可加入物料计划，已跳过 ${skippedCount} 行非采购件`)
  } else {
    ElMessage.info('所选行均已存在于物料计划中，未重复加入')
  }
}


/**
 * 右侧勾选的行 <- 移除（前端移除；若为库中已有行则登记待删除，保存时真正删除）。
 */
const onMoveToLeft = async () => {
  if (!rightSelectedRows.value.length) {
    ElMessage.warning('请先在右侧明细表勾选要移除的行')
    return
  }
  try {
    await ElMessageBox.confirm('确认移除选择的记录？', '提示', { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' })
  } catch (e) {
    return
  }
  // 已审核（审核码 Y）的行只读，不允许移除
  const locked = rightSelectedRows.value.filter(isRowLocked)
  const removable = rightSelectedRows.value.filter(r => !isRowLocked(r))
  if (!removable.length) {
    ElMessage.warning(`勾选的 ${locked.length} 行均已审核（审核码 Y），不允许移除`)
    return
  }
  const removeSet = new Set(removable)
  for (const r of removable) {
    if (!r._isNew) {
      pendingDeleteList.value.push({
        sfakucent: form.enterpriseCode || '60',
        sfakucsite: form.site || 'NBYL',
        sfakuc004: r.orderno ?? '',
        sfakuc005: r.orderseq ?? '',
        sfakuc002: r.itemno ?? '',
        sfakuc001: r.pmdocno ?? '',
        sfakuc0012: r.pmseq ?? '',
        sfakuc010: woKeyOf(r)   // 工单号入删除主键：只删本工单的行，不动同订单项次下其他工单
      })
    }
  }
  scheduledList.value = scheduledList.value.filter(r => !removeSet.has(r))
  if (removeSet.has(currentRightRow.value)) currentRightRow.value = null
  const keys = new Set()
    for (const r of scheduledList.value) keys.add(`${r.orderno ?? ''}||${r.orderseq ?? ''}||${r.itemno ?? ''}||${r.pmdocno ?? ''}||${r.pmseq ?? ''}||${woKeyOf(r)}`)
  scheduledKeys.value = keys
  renumberRight()
  rightSelectedRows.value = []
  rightTableRef.value?.clearSelection?.()
  ElMessage.success(`已移除 ${removeSet.size} 行${locked.length ? `，另有 ${locked.length} 行已审核不可移除` : ''}`)
}

/** 保存字段快照（前端字段名，用于脏检查） */
const SAVE_FIELDS = ['orderno', 'orderseq', 'itemno', 'orderqty', 'pmdocno', 'pmseq', 'planqty', 'reqdate', 'pmdbqty', 'recvqty', 'sfakuc020', 'sfakucstus']
/**
 * 自动计算齐套性「增量模式」专用：行的「落库值快照」，保存时判断该行是否真的需要写回。
 * 与 toSfakucSaveRow 的落库字段对齐（不含 8 列主键），覆盖：
 *   - 行结构字段（orderqty/pmdbqty/recvqty/planqty/reqdate/sfakuc020/sfakucstus）
 *   - 随发料实时变化的未领量 sfakuc014（woUnissued，刷新 sfba016 后会变）
 *   - 成套计算结果 sfakuc017(可供应量)/sfakuc018(成套数)/sfakuc021(库存总量)
 *   - 优先级 sfakuc015 / 开工完工日 sfakuc012/013
 * 注意：普通 SAVE_FIELDS 不含齐套结果列，isRowDirty 检测不到未领量/齐套数变化，
 *       故增量保存必须用本快照判断，否则车间发料后齐套标志翻转却不回写。
 */
const calcSnapshotOf = (r) => ({
  sfakuc011: r?.orderqty ?? '',
  sfakuc003: r?.pmdbqty ?? '',
  sfakuc009: (r?.isSubWorkOrder || String(r?.pmseq ?? '').trim() === '0') ? (r?.recvqty ?? '') : '',
  sfakuc016: r?.planqty ?? '',
  sfakuc006: r?.reqdate ?? '',
  sfakuc014: woUnissued(r),
  sfakuc015: r?.sfahucseq ?? r?.sfakuc015 ?? '',
  sfakuc017: r?.availQty ?? '',
  sfakuc018: r?.kitQty ?? '',
  sfakuc020: r?.sfakuc020 ?? '',
  sfakuc021: r?.stockQty ?? '',
  sfakucstus: r?.sfakucstus ?? '',
  sfakuc012: r?.sfaa019 ?? '',
  sfakuc013: r?.sfaa020 ?? ''
})
const isCalcChanged = (r) => {
  if (!r || !r._calcSnapshot) return true   // 无快照（新行 / 非加载行）一律保存
  const cur = calcSnapshotOf(r)
  for (const k of Object.keys(cur)) {
    if (String(cur[k] ?? '') !== String(r._calcSnapshot[k] ?? '')) return true
  }
  return false
}
const saveFieldsOf = (r) => {
  const o = {}
  for (const k of SAVE_FIELDS) o[k] = r?.[k] ?? ''
  return o
}
const isRowDirty = (r) => {
  if (!r || !r._origin) return true // 新插入的行（_origin 为 null）一律提交
  const cur = saveFieldsOf(r)
  for (const k of SAVE_FIELDS) {
    if (String(cur[k] ?? '') !== String(r._origin[k] ?? '')) return true
  }
  return false
}
/** 将前端行映射为 sfakuc 列名，供保存接口提交 */
const toSfakucSaveRow = (r) => ({
  sfakucent: form.enterpriseCode || '60',
  sfakucsite: form.site || 'NBYL',
      sfakuc004: r.orderno ?? '',
      sfakuc005: r.orderseq ?? '',
      sfakuc002: r.itemno ?? '',
      sfakuc003: r.pmdbqty ?? '',   // 请购单数量（落库：更新/插入均写）
      sfakuc011: r.orderqty ?? '',
  sfakuc001: r.pmdocno ?? '',
  sfakuc0012: r.pmseq ?? '',
  sfakuc016: r.planqty ?? '',
  sfakuc006: r.reqdate ?? '',
  // 工单号/开工日期/完工日期：点「>」从中间表带出，随保存落库（只读展示，不手工改）
  sfakuc010: r.sfaadocno ?? '',
  sfakuc012: r.sfaa019 ?? '',
  sfakuc013: r.sfaa020 ?? '',
  // 工单未领量 = sfba013 - sfba016；回显行沿用库里的 sfakuc014，避免被空值覆盖
  sfakuc014: woUnissued(r),
  // 工单优先级：取左表 sfahucseq，回显行沿用库里的 sfakuc015
  sfakuc015: r.sfahucseq ?? r.sfakuc015 ?? '',
  // 自制件/委外件用对应工单代请购单：工单入库数落 sfakuc009；
  // 采购件留空，让「已收货数量」仍按请购单实时从 pmdo_t 汇总（请购序号 0 为自制/委外件标志）
  sfakuc009: (r.isSubWorkOrder || String(r.pmseq ?? '').trim() === '0') ? (r.recvqty ?? '') : '',
  // 库存可供应量 sfakuc017、成套数 sfakuc018（自动计算齐套性时算出）
  sfakuc017: r.availQty ?? '',
  sfakuc018: r.kitQty ?? '',
  sfakuc020: r.sfakuc020 ?? '',     // 是否关联请购单 Y/N（未关联自动匹配时写入）
  sfakuc021: r.stockQty ?? '',      // 库存总数量（物料成套计算时合计的库存数，写入新列 sfakuc021）
  sfakucstus: r.sfakucstus ?? '',   // 审核码 Y/N（点「审核」置 Y 后随保存落库）
  // 加载快照（_origin）里的旧值：供后端判断「请购单号/序号」「需求日期」是否被改过，
  // 改过则回写 pmdb050/pmdb030 并记录变更历程 logiuc_t。新增行没有快照，不参与。
  oldPmdocno: r._origin?.sfakuc001 ?? '',
  oldPmseq: r._origin?.sfakuc0012 ?? '',
  oldReqdate: r._origin?.sfakuc006 ?? ''
})

/**
 * 保存：将"新增/被编辑"的行与"被移除"的行提交到后端 /saveMaterialPlan（已实现：先删 deleted 再 upsert added）。
 * 请求体：{ ent, site, orderno, orderseq, added:[sfakuc 列], deleted:[{sfakucent,sfakucsite,sfakuc004,sfakuc005,sfakuc002,sfakuc001,sfakuc0012}] }
 */
const onSaveSchedule = async () => {
  const changed = scheduledList.value.filter(isRowDirty)
  // 请购单号(sfakuc001)+请购序号(sfakuc0012)是后端主键的一部分，为空时后端会直接跳过整行
  // （静默不保存，用户以为存进去了）。这里拆分：有请购单的正常保存，缺请购单的跳过并提示品号。
  const missingReq = (r) => !String(r.pmdocno ?? '').trim() || !String(r.pmseq ?? '').trim()
  // 占位行（库存/无对应请购单，序号 0）在 sfakuc_t 主键下可能重复，保存前全局去重避免 ORA-00001
  const { unique: savable, merged } = dedupeRowsByPk(changed.filter((r) => !missingReq(r)))
  const skipped = changed.filter(missingReq)
  if (!savable.length && !pendingDeleteList.value.length) {
    if (skipped.length) {
      const names = skipped.slice(0, 3).map((r) => r.itemno || r.itemName || '?').join('、')
      const more = skipped.length > 3 ? ` 等 ${skipped.length} 行` : ''
      ElMessage.warning(`这 ${skipped.length} 行的「请购单号」或「请购序号」为空，无法保存：${names}${more}。请先在右表为它们选择请购单号`)
    } else {
      ElMessage.warning('没有发生变化的行，无需保存')
    }
    return
  }
  const payload = {
    ent: form.enterpriseCode || '60',
    site: form.site || 'NBYL',
    orderno: selectedOrderNo.value,
    orderseq: selectedOrderSeq.value,
    // 变更历程 logiuc001：当前登录用户中文姓名
    userName: localStorage.getItem('USER_NAME') || '',
    added: savable.map(toSfakucSaveRow),
    deleted: pendingDeleteList.value
  }
  try {
    const res = await saveMaterialPlan(payload)
    if (res.data?.success === false || res.data?.code === 'E') {
      ElMessage.error('保存失败: ' + (res.data?.message || '未知错误'))
      return
    }
    let tip = `已保存 ${savable.length} 行，删除 ${pendingDeleteList.value.length} 行`
    if (skipped.length) {
      const names = skipped.slice(0, 3).map((r) => r.itemno || r.itemName || '?').join('、')
      const more = skipped.length > 3 ? ` 等 ${skipped.length} 行` : ''
      tip += `；${skipped.length} 行因「请购单号」为空未保存：${names}${more}`
    }
    if (merged) tip += `；${merged} 行因 8 列主键（含工单号）完全重复被合并未单独落库`
    ElMessage.success(tip)
    if (Number(res.data?.logFailCount || 0) > 0) {
      ElMessage.warning(`有 ${res.data.logFailCount} 条变更历程写入 logiuc_t 失败（主数据已保存），请检查该表必填列`)
    }
    pendingDeleteList.value = []
    await loadMaterialPlan(selectedOrderNo.value, selectedOrderSeq.value, lastQueryWorkOrders)
    // 重载后的联动列回填已在 loadMaterialPlan 内统一执行（fillLoadedRowExtras）
    // 被跳过的行（请购单号为空）不在库中，重载会把它们冲掉，这里重新挂回，避免用户已填的数据丢失
    if (skipped.length) {
      const keep = skipped.map((r) => ({ ...r }))
      scheduledList.value = scheduledList.value.concat(keep)
      renumberRight()
      const keys = new Set(scheduledKeys.value)
      for (const r of keep) {
        keys.add(`${r.orderno ?? ''}||${r.orderseq ?? ''}||${r.itemno ?? ''}||${r.pmdocno ?? ''}||${r.pmseq ?? ''}||${woKeyOf(r)}`)
      }
      scheduledKeys.value = keys
      ElMessage.warning(`有 ${skipped.length} 行未保存：「请购单号」为空，已保留在右表，补选后请再次保存`)
    }
  } catch (err) {
    ElMessage.error('保存失败: ' + (err.response?.data?.message || err.message))
  }
}

/**
 * 审核：把右表当前勾选行的审核码设为 Y，并只把这批行保存到 sfakuc_t。
 * 不重载整表，避免冲掉当前筛选或其它尚未保存的编辑；审核码改在行上后立即显示。
 * 已审核行跳过；请购单号/序号为空的行无法落库，不参与审核。
 */
const auditCheckedRows = async () => {
  const checked = rightSelectedRows.value.filter(r => r && scheduledList.value.includes(r))
  if (!checked.length) {
    ElMessage.warning('请先在右表勾选要审核的行')
    return
  }
  const targets = checked.filter(r => !isRowLocked(r))
  if (!targets.length) {
    ElMessage.info('勾选的行均已审核')
    return
  }
  const missingReq = (r) => !String(r.pmdocno ?? '').trim() || !String(r.pmseq ?? '').trim()
  const savable = targets.filter(r => !missingReq(r))
  if (!savable.length) {
    ElMessage.warning('勾选行的「请购单号」或「请购序号」为空，请先补选后再审核')
    return
  }
  const prev = savable.map(r => r.sfakucstus ?? '')
  for (const r of savable) r.sfakucstus = 'Y'
  const payload = {
    ent: form.enterpriseCode || '60',
    site: form.site || 'NBYL',
    orderno: selectedOrderNo.value,
    orderseq: selectedOrderSeq.value,
    userName: localStorage.getItem('USER_NAME') || '',
    added: savable.map(toSfakucSaveRow),
    deleted: []
  }
  const rollback = () => savable.forEach((r, i) => { r.sfakucstus = prev[i] })
  try {
    const res = await saveMaterialPlan(payload)
    if (res.data?.success === false || res.data?.code === 'E') {
      rollback()
      ElMessage.error('审核失败: ' + (res.data?.message || '未知错误'))
      return
    }
    for (const r of savable) {
      r._isNew = false
      r._origin = saveFieldsOf(r)   // 更新快照，避免之后重复提交
    }
    const skipped = targets.length - savable.length
    ElMessage.success(`已审核 ${savable.length} 行${skipped ? `，${skipped} 行因请购单信息不全未审核` : ''}`)
  } catch (err) {
    rollback()
    ElMessage.error('审核失败: ' + (err.response?.data?.message || err.message))
  }
}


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
 *  收起右侧物料计划表、展开中间 BOM 工单表并铺满整个区域（不留 5px 残留）。 */
const onCtxOrderDetail = () => {
  middleCollapsed.value = false
  rightCollapsed.value = true
  ElMessage.success('已切换：BOM 工单表最大化')
}

/* ---- 命令 2：显示物料计划 ----
 *  收起中间 BOM 工单表、展开右侧物料计划表占满其余宽度（不留 5px 残留）。 */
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
  // 折叠态时最左侧只占 26px 窄条且无分隔条，据此推算当前右侧实际宽度
  const oldUnfinished = unfinishedCollapsed.value ? 26 : unfinishedWidth.value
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
 * 调 /queryMaterialPlan，返回结果填入右侧明细表，并构建 订单号+订单序号+品号 命中集合用于左侧高亮。
 * orderNo / orderSeq 不传时回退到单头表单值。
 */
/** 最近一次查询使用的工单号列表：保存后重载时保持原查询范围，避免按工单号查出的行被冲掉 */
let lastQueryWorkOrders = []
/** 分批加载：每页行数；rightHasMore 后端是否还有下一页；rightLoadedCount 已从后端加载的行数（翻页偏移） */
const PAGE_SIZE = 1000
const rightHasMore = ref(false)
const loadMoreLoading = ref(false)
let rightLoadedCount = 0
let lastQueryExtra = {}
const loadMaterialPlan = async (orderNo, orderSeq, workOrders = [], extra = {}, opts = {}) => {
  const append = !!opts.append
  if (!append) {
    lastQueryWorkOrders = Array.isArray(workOrders) ? [...workOrders] : []
    lastQueryExtra = { ...(extra || {}) }
  }
  // 左表三键范围（工单号|订单号|订单序号）：右表「查询」默认来源，分页续页沿用同一批
  const leftKeys = Array.isArray(extra.leftKeys) ? extra.leftKeys : []
  rightLoading.value = true
  highlightWorkOrderNo.value = ''   // 重载后清除工单高亮与过滤
  filterWorkOrderNo.value = ''
  try {
    const cond = {
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      orderno: orderNo ?? selectedOrderNo.value,
      orderseq: orderSeq ?? selectedOrderSeq.value,
      lang: form.lang || 'zh_CN',
      // 宿主单头的高级过滤条件：右表独立查询时直接下推到 sfakuc_t / sfahuc_t / sfaa_t。
      // sfaa068 参数名沿用历史命名，2026-11-28 起后端实际按 sfahuc_t.sfahuc008（排程档成本中心）
      // 过滤，与左表「车间计划排程」口径一致（原 sfaa068 口径会查出左表没有的订单）
      itemno: extra.itemNo || '',
      workorder: extra.workOrderNo || '',
      sfaa068: Array.isArray(extra.costCenter) ? extra.costCenter.join(',') : (extra.costCenter || ''),
      sfaastus: Array.isArray(extra.workOrderStatus) ? extra.workOrderStatus.join(',') : (extra.workOrderStatus || ''),
      sfaadocdt_start: extra.docDateStart || '',
      sfaadocdt_end: extra.docDateEnd || '',
      sfaa019_start: extra.planStartStart || '',
      sfaa019_end: extra.planStartEnd || '',
      sfaa020_start: extra.planEndStart || '',
      sfaa020_end: extra.planEndEnd || ''
    }
    // 未录订单条件时，按左侧车间排程带出的工单号批量查询
    if (workOrders.length) cond.workorders = workOrders.join(',')
    // 左表键范围（工单号|订单号|序号|品号）：优先级高于仅工单号。
    // 第4段品号可选：库存项工单号='库存'/'可供应库存'，同订单项次有多个库存品号行，必须带品号才能精确定位。
    if (leftKeys.length) {
      cond.leftkeys = leftKeys.map(k =>
        [k.workOrderNo, k.orderNo, k.orderSeq, k.itemNo || ''].join('|')
      ).join(',')
    }
    // 分批加载：每页固定行数；续页带已加载行数作为 offset。
    // noOffset：左表三键分批查询时，每批是不同的键集合（不是同一结果集的续页），不能按行偏移跳行。
    cond.limit = PAGE_SIZE
    if (append && !opts.noOffset) cond.offset = rightLoadedCount
    const res = await queryMaterialPlan(cond)
    if (res.data?.success === false) {
      ElMessage.warning(res.data?.message || '查询物料计划失败')
      if (!append) {
        scheduledList.value = []
        scheduledKeys.value = new Set()
      }
      return
    }
    const rows = res.data?.data ?? res.data?.list ?? []
    const list = Array.isArray(rows) ? rows : []
    // 2026-11-28 双保险后置过滤：左表三键模式下，把 (工单号|订单号|订单序号) 不在本批键集合里的行
    // 直接丢弃，杜绝任何环节（后端分支、分页、批量合并）把左表范围外的订单带进右表。
    // 注意 getLeftKeys 传来的键没有第4段品号，库存行（工单号='库存'/'可供应库存'）按三键即可命中。
    let allowedKeys = null
    if (leftKeys.length) {
      allowedKeys = new Set(leftKeys.map((k) =>
        `${String(k.workOrderNo ?? '').trim()}||${String(k.orderNo ?? '').trim()}||${String(k.orderSeq ?? '').trim()}`))
    }
    const listInScope = allowedKeys
      ? list.filter((r) => allowedKeys.has(`${String(r.sfaadocno ?? '').trim()}||${String(r.orderno ?? '').trim()}||${String(r.orderseq ?? '').trim()}`))
      : list
    // 有行被过滤掉时本批行数不再等于后端返回行数，「加载更多」翻页会越过范围外行，直接关掉 hasMore
    rightHasMore.value = !!res.data?.hasMore && listInScope.length === list.length
    if (!listInScope.length && !append) {
      ElMessage.info(extra.workOrderNo
        ? `工单 ${extra.workOrderNo} 暂无已保存的物料计划数据，可在左表勾选后点「>」展开并保存`
        : workOrders.length
          ? `左侧 ${workOrders.length} 个工单暂无已保存的物料计划数据`
          : '该订单暂无已保存的物料计划数据')
    }
    const baseIndex = append ? scheduledList.value.length : 0
    const mapped = listInScope.map((r, i) => ({
      ...r,
      // 后端返回列统一转小写(itemName→itemname/itemSpec→itemspec)，归一化回列绑定的驼峰字段
      itemName: r.itemName ?? r.itemname ?? '',
      itemSpec: r.itemSpec ?? r.itemspec ?? '',
      // 工单未领量：保存写入 sfakuc014，查询回显取回（后端列名会统一转小写）
      unissuedQty: r.unissuedQty ?? r.unissuedqty ?? '',
      // 工单优先级：保存写入 sfakuc015，查询回显取回，供再次保存时原样写回
      sfakuc015: r.sfakuc015 ?? '',
      // 库存可供应量 sfakuc017 / 成套数 sfakuc018：自动计算写入，刷新后回显（后端列名统一转小写）
      availQty: r.availQty ?? r.availqty ?? '',
      kitQty: r.kitQty ?? r.kitqty ?? '',
      kitFlag: r.kitFlag ?? r.kitflag ?? '',     // 是否齐套 Y/N（自动计算回写）
      sfakuc020: r.sfakuc020 ?? '',               // 是否关联请购单 Y/N（自动计算回写）
      stockQty: r.stockQty ?? '',                 // 库存总数量（sfakuc021，物料成套计算时写入）
      // 需求日期：保存写入 sfakuc006，查询回显取回（自制件由自动计算填入工单预计完工日；采购件为请购单需求日）
      reqdate: r.reqdate ?? r.sfakuc006 ?? '',
      sfakucstus: r.sfakucstus || 'N',           // 审核码 Y/N（历史 NULL 按未审核 N 展示；Y 行只读）
      _isNew: false,            // 来自库中的行，非新增
      _origin: saveFieldsOf(r), // 记录快照，供保存时脏检查（仅真实改动才会提交）
      _calcSnapshot: calcSnapshotOf(r), // 增量模式：落库值快照（含未领量/齐套结果），保存时据此跳过未变更行
      项次: baseIndex + i + 1
    }))
    scheduledList.value = append ? [...scheduledList.value, ...mapped] : mapped
    // 累计已从后端加载的行数，作为下一页 offset（按后端返回行数累计，offset 语义不变）
    rightLoadedCount = append ? rightLoadedCount + list.length : list.length
    currentRightRow.value = null // 重新载入后清空单击选中行
    const keys = new Set()
    for (const r of scheduledList.value) {
      keys.add(`${r.orderno ?? ''}||${r.orderseq ?? ''}||${r.itemno ?? ''}||${r.pmdocno ?? ''}||${r.pmseq ?? ''}||${woKeyOf(r)}`)
    }
    scheduledKeys.value = keys
    // 查询/重载后统一补齐联动列：订单未排量、请购可排余量、品名规格兜底、成本中心名称
    await fillLoadedRowExtras()
  } catch (err) {
    ElMessage.error('获取物料计划失败: ' + (err.response?.data?.message || err.message))
    if (!append) {
      scheduledList.value = []
      scheduledKeys.value = new Set()
    }
  } finally {
    rightLoading.value = false
  }
}

/** 加载下一页（offset 翻页），追加到右表末尾 */
const loadNextPage = async () => {
  if (!rightHasMore.value || loadMoreLoading.value) return
  loadMoreLoading.value = true
  try {
    await loadMaterialPlan(selectedOrderNo.value, selectedOrderSeq.value,
      lastQueryWorkOrders, lastQueryExtra, { append: true })
  } finally {
    loadMoreLoading.value = false
  }
}

/** 成本中心编码 -> 名称 映射（懒加载一次，/queryDept） */
const deptNameMap = ref({})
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
    for (const item of list) {
      const code = String(get(item, 'ooefl001')).trim()
      const name = String(get(item, 'ooefl003')).trim()
      if (code) map[code] = name
    }
    if (Object.keys(map).length) {
      deptNameMap.value = map
      deptMapLoaded = true
    }
  } catch (e) {
    // 查询失败则名称留空，不影响主流程
  }
}

/**
 * 「按订单批次管控」物料（2026-11-24 用户口径）：
 *   品名(imaal003) 命中 imaduc_t.imaduc001 关键字（不干胶 / 外箱 / 外盖 / 彩盒）的包装物料，
 *   仓库里这类物料的批次号 inag006 = 「订单号-订单项次」（如 YLS103-260900108-4），是专单专用库存。
 *   检查库存时只能用「批次中的订单号 == 右表该行订单号」的批次；订单号后面的 '-订单项次' 不一致没关系，
 *   但订单号必须完全一样，不能让 A 订单占用 B 订单的包装材料（原口径按品号 SUM(inag008) 会串用）。
 * 关键字按 账套(ent)+据点(site) 从 imaduc_t 取回并缓存一次（业务维护表，一轮计算内不变）；
 * 接口失败时缓存空列表 → 全部按普通品号汇总口径降级，不阻断自动计算。
 * 坑点：判断依据必须是「品名」而不是品号/规格；appendRowsInternal 已在 fillStockQty 之前
 *       从 imaal_t 补齐 itemName，这里再兜底取 itemNameCache，避免个别行品名尚未回填时漏判。
 */
let lotControlKeywords = []
let lotControlKeywordsKey = ''
const ensureLotControlKeywords = async () => {
  const ent = form.enterpriseCode || '60'
  const site = form.site || 'NBYL'
  const key = `${ent}||${site}`
  if (lotControlKeywordsKey === key) return lotControlKeywords
  try {
    const res = await queryLotControlKeywords({ ent, site })
    const list = res.data?.keywords ?? res.data?.data ?? []
    lotControlKeywords = (Array.isArray(list) ? list : [])
      .map(k => String(k ?? '').trim()).filter(Boolean)
  } catch (e) {
    lotControlKeywords = []
  }
  // 失败也记 key：避免一轮计算里反复重试；空列表即降级为普通品号汇总口径
  lotControlKeywordsKey = key
  return lotControlKeywords
}
const isLotOrderItem = (r) => {
  if (!lotControlKeywords.length || !r) return false
  const itemNo = String(r.itemno ?? r.sfahuc002 ?? '').trim()
  // 用 || 而不是 ?? 兜底：行上品名可能是空串（尚未回填），此时仍要取缓存里的品名
  const name = String(r.itemName ?? '').trim() || String(itemNameCache.value[itemNo]?.name ?? '').trim()
  if (!name) return false
  return lotControlKeywords.some(k => name.includes(k))
}

/**
 * 右表「库存总数量」：按品号批量查 inag_t + inaa_t 账面库存 SUM(inag008)，
 * 等价于 SQL 中 inag001 = sfba006 的 OUTER APPLY 汇总，改为批量接口避免逐行 N+1。
 * 同品号去重、每批最多 1000 个；只补 stockQty 为空的行，查询失败则留空不阻断。
 * 2026-11-24 分流：品名命中 imaduc_t 关键字的行改走 /queryStockByItemOrders，
 *   按「品号 + 本行订单号」取 inag006 批次匹配的专属库存；其余行维持原按品号汇总口径。
 *   手动「>」与自动计算共用本函数，两个入口结果一致。
 */
const fillStockQty = async (rows = []) => {
  const targets = (Array.isArray(rows) ? rows : []).filter(
    (r) => r && (r.stockQty === '' || r.stockQty === null || r.stockQty === undefined)
  )
  if (!targets.length) return
  await ensureLotControlKeywords()
  const lotRows = []
  const normalRows = []
  for (const r of targets) {
    if (isLotOrderItem(r)) lotRows.push(r)
    else normalRows.push(r)
  }
  // 1) 普通物料：按品号汇总（原有逻辑完全不变）
  if (normalRows.length) {
    const byItem = new Map()
    for (const r of normalRows) {
      const no = String(r.itemno ?? r.sfahuc002 ?? '').trim()
      if (!no) continue
      if (!byItem.has(no)) byItem.set(no, [])
      byItem.get(no).push(r)
    }
    const items = [...byItem.keys()]
    const stockMap = new Map()
    const fetched = new Set()
    // 每批 1000 个品号（后端上限 1000）：原来 200 一批，库存大表会被反复全量扫描，批量放大后扫描次数降到 1/5
    const BATCH = 1000
    for (let i = 0; i < items.length; i += BATCH) {
      const batch = items.slice(i, i + BATCH)
      try {
        const res = await queryStockByItems({
          ent: form.enterpriseCode || '60',
          site: form.site || 'NBYL',
          items: batch
        })
        if (res.data?.success === false) continue
        const list = res.data?.data ?? res.data?.list ?? []
        for (const it of (Array.isArray(list) ? list : [])) {
          const no = String(it.itemno ?? it.ITEMNO ?? '').trim()
          if (no) stockMap.set(no, it.stockqty ?? it.STOCKQTY ?? 0)
        }
        for (const no of batch) fetched.add(no)
      } catch (e) {
        // 查询失败留空，不阻断主流程
      }
    }
    for (const [no, list] of byItem) {
      if (!fetched.has(no)) continue
      const qty = stockMap.has(no) ? stockMap.get(no) : 0
      for (const r of list) {
        // 查询返回前右表已被重载：旧行对象不在当前列表，丢弃这次回填
        if (rows.indexOf(r) === -1) continue
        r.stockQty = qty
      }
    }
  }
  if (!lotRows.length) return
  // 2) 按订单批次管控物料：按 (品号, 订单号) 去重后批量查专属库存。
  //    订单号为空的行无法匹配任何批次，库存直接按 0（宁可判不齐套，也不能串用别的订单库存）。
  const byPair = new Map()
  const noOrderRows = []
  for (const r of lotRows) {
    const no = String(r.itemno ?? r.sfahuc002 ?? '').trim()
    const ord = String(r.orderno ?? r.sfahuc004 ?? '').trim()
    if (!no) continue
    if (!ord) { noOrderRows.push(r); continue }
    const k = `${no}||${ord}`
    if (!byPair.has(k)) byPair.set(k, { itemno: no, orderno: ord, rows: [] })
    byPair.get(k).rows.push(r)
  }
  const pairs = [...byPair.values()].map(({ itemno, orderno }) => ({ itemno, orderno }))
  const pairStock = new Map()
  const fetchedPair = new Set()
  // 每批 200 对：后端把对拼成 DUAL 内联视图，控制 UNION ALL 分支数与 SQL 长度
  const LOT_BATCH = 200
  for (let i = 0; i < pairs.length; i += LOT_BATCH) {
    const batch = pairs.slice(i, i + LOT_BATCH)
    try {
      const res = await queryStockByItemOrders({
        ent: form.enterpriseCode || '60',
        site: form.site || 'NBYL',
        pairs: batch
      })
      if (res.data?.success === false) continue
      const list = res.data?.data ?? res.data?.list ?? []
      for (const it of (Array.isArray(list) ? list : [])) {
        const itNo = String(it.itemno ?? it.ITEMNO ?? '').trim()
        const itOrd = String(it.orderno ?? it.ORDERNO ?? '').trim()
        if (itNo && itOrd) pairStock.set(`${itNo}||${itOrd}`, it.stockqty ?? it.STOCKQTY ?? 0)
      }
      for (const p of batch) fetchedPair.add(`${p.itemno}||${p.orderno}`)
    } catch (e) {
      // 该批保持空值（computeAvailability 按 0 处理）：绝不能退回按品号汇总，否则会串用其他订单库存
    }
  }
  for (const [k, group] of byPair) {
    if (!fetchedPair.has(k)) continue
    const qty = pairStock.has(k) ? pairStock.get(k) : 0   // 无匹配批次行 = 该订单没有可用库存
    for (const r of group.rows) {
      if (rows.indexOf(r) === -1) continue
      r.stockQty = qty
    }
  }
  for (const r of noOrderRows) {
    if (rows.indexOf(r) === -1) continue
    r.stockQty = 0
  }
}

/** 查询回显的行补 订单可排数量 与 成本中心名称 */
const fillLoadedRowExtras = async () => {
  if (!scheduledList.value.length) return
  // 1) 订单可排数量 = 订单需求量(sfahuc011) - 已排数量(ypgds，按 订单号+订单序号+品号 查)
  const keySet = new Set()
  for (const r of scheduledList.value) {
    // 重载行(queryMaterialPlan)字段为 orderno/orderseq/itemno/orderqty；sfahuc004/005/002/011 为兼容兜底
    const k = `${String(r.orderno ?? r.sfahuc004 ?? '').trim()}||${String(r.orderseq ?? r.sfahuc005 ?? '').trim()}||${String(r.itemno ?? r.sfahuc002 ?? '').trim()}`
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
        for (const r of scheduledList.value) {
          if (String(r.orderno ?? r.sfahuc004 ?? '').trim() === oNo
            && String(r.orderseq ?? r.sfahuc005 ?? '').trim() === oSeq
            && String(r.itemno ?? r.sfahuc002 ?? '').trim() === itemNo) {
            r.orderSchedulableQty = calcOrderSchedulableQty(toNumOrNull(r.orderqty ?? r.sfahuc011), ypgds)
          }
        }
      } catch (e) {
        // 查询失败留空，不阻断
      }
    }))
  }
  // 2) 订单未排量（按 订单号+订单序号+品号 批量查，随订单号联动）
  await fillOrderUnscheduledQty()
  // 3) 请购可排余量（按 请购单号+请购序号+品号 批量查，随请购单联动）
  await fillReqSchedulableQty()
  // 4) 品名（按品号查 /searchItemDesc）
  await Promise.all(scheduledList.value.map((r) => ensureItemName(r)))
  // 4.5) 补货策略（按品号查 imaf_t，与品名解耦独立补足，确保「补货策略」列始终有值）
  await fillMakeType(scheduledList.value)
  // 3) 成本中心名称（按 sfahuc008 从 /queryDept 映射补齐）
  await ensureDeptNameMap()
  const map = deptNameMap.value
  for (const r of scheduledList.value) {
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
  // 5) 库存总数量（按品号批量查 inag_t，仅嵌入模式展示该列）
  if (props.embedded) await fillStockQty(scheduledList.value)
  // 6) 工单项次 / 工单已发料量（回显行不含这两列，按工单号回查 /queryWorkOrder 补齐）
  await fillWoItemSeq()
}

/** 工单号 -> { 品号: { sfbaseq, sfba016 } } 缓存（/queryWorkOrder 回查结果，同工单只查一次） */
const woItemSeqCache = ref({})
/**
 * 回显补「工单项次(sfbaseq) / 工单已发料量(sfba016)」：
 * 这两列随展开行带出但不落库（sfakuc_t 无对应列），保存后重载会丢失，
 * 这里按工单号回查 /queryWorkOrder（结果缓存），把明细按 品号 匹配回填。已有值不覆盖。
 */
const fillWoItemSeq = async () => {
  if (!scheduledList.value.length) return
  const woSet = new Set()
  for (const r of scheduledList.value) {
    const wo = String(r.sfaadocno ?? '').trim()
    // 「库存」/「可供应库存」行无对应工单，回查必然失败，直接跳过
    if (wo && !isStockWorkOrder(wo) && (!String(r.sfbaseq ?? '').trim() || !String(r.sfba016 ?? '').trim())) woSet.add(wo)
  }
  const woList = [...woSet].filter((wo) => !woItemSeqCache.value[wo])
  const CONCURRENCY = 6
  for (let i = 0; i < woList.length; i += CONCURRENCY) {
    await Promise.all(woList.slice(i, i + CONCURRENCY).map(async (wo) => {
      try {
        const res = await queryWorkOrder(wo)
        const detail = res.data?.head?.[0]?.detail || []
        const m = {}
        for (const d of detail) {
          const item = String(d.sfba006 ?? '').trim()
          if (item && !m[item]) m[item] = { sfbaseq: d.sfbaseq ?? '', sfba016: d.sfba016 ?? '' }
        }
        woItemSeqCache.value = { ...woItemSeqCache.value, [wo]: m }
      } catch (e) {
        // 查询失败也记空映射，避免同一工单反复重试
        woItemSeqCache.value = { ...woItemSeqCache.value, [wo]: {} }
      }
    }))
  }
  for (const r of scheduledList.value) {
    const wo = String(r.sfaadocno ?? '').trim()
    const item = String(r.itemno ?? '').trim()
    const m = woItemSeqCache.value[wo]
    if (!m) continue
    const rec = m[item]
    if (!rec) continue
    if (!String(r.sfbaseq ?? '').trim() && rec.sfbaseq) r.sfbaseq = rec.sfbaseq
    if (!String(r.sfba016 ?? '').trim() && rec.sfba016) r.sfba016 = rec.sfba016
  }
}

/**
 * 右表联动补「订单未排量」：订单未排量 = 订单需求量 - 已排程数量合计(SUM sfakuc016)
 * 按 订单号+订单序号+品号 去重后批量请求 /queryOrderUnscheduledQty，再把返回值回填到匹配行。
 * 触发时机：右表变动时（新增行 / 保存后重载）由调用方触发，保证未排量随订单号联动显示。
 */
const fillOrderUnscheduledQty = async () => {
  if (!scheduledList.value.length) return
  const keyMap = new Map() // k -> 请求项
  for (const r of scheduledList.value) {
    const oNo = String(r.orderno ?? r.sfahuc004 ?? '').trim()
    const oSeq = String(r.orderseq ?? r.sfahuc005 ?? '').trim()
    const itemNo = String(r.itemno ?? r.sfahuc002 ?? '').trim()
    const k = `${oNo}||${oSeq}||${itemNo}`
    if (!keyMap.has(k)) {
      keyMap.set(k, {
        sfahuc004: oNo,
        sfahuc005: oSeq,
        sfahuc002: itemNo,
        orderqty: String(r.orderqty ?? r.sfahuc011 ?? '') || '0'
      })
    }
  }
  const items = [...keyMap.values()].filter((it) => it.sfahuc004 && it.sfahuc005 && it.sfahuc002)
  if (!items.length) return
  try {
    const res = await queryOrderUnscheduledQty({
      sfahucent: form.enterpriseCode || '60',
      sfahucsite: form.site || 'NBYL',
      items
    })
    const list = res.data?.list ?? []
    const matchMap = new Map()
    for (const it of list) {
      const k = `${String(it.sfahuc004 ?? '').trim()}||${String(it.sfahuc005 ?? '').trim()}||${String(it.sfahuc002 ?? '').trim()}`
      matchMap.set(k, it.orderUnscheduledQty)
    }
    for (const r of scheduledList.value) {
      const k = `${String(r.orderno ?? r.sfahuc004 ?? '').trim()}||${String(r.orderseq ?? r.sfahuc005 ?? '').trim()}||${String(r.itemno ?? r.sfahuc002 ?? '').trim()}`
      if (matchMap.has(k)) r.orderUnscheduledQty = matchMap.get(k)
    }
  } catch (e) {
    // 查询失败留空，不阻断主流程
  }
}

/**
 * 右表联动补「请购可排余量」：请购单可排数量 = 请购单数量(pmdb006) - 已排程数量合计(SUM sfakuc016)
 * 按 请购单号(sfakuc001)+请购序号(sfakuc0012)+品号(sfakuc002) 去重后批量请求
 * /queryRequisitionSchedulableQty，把返回值回填到匹配行的 reqRemainQty。
 * 触发时机：右表变动时（新增行 / 保存后重载）由调用方触发；选下拉请购单时由 onRequisitionChange 直接带出。
 */
const fillReqSchedulableQty = async () => {
  if (!scheduledList.value.length) return
  const keyMap = new Map() // k -> 请求项
  for (const r of scheduledList.value) {
    const docno = String(r.pmdocno ?? r.sfakuc001 ?? '').trim()
    const seq = String(r.pmseq ?? r.sfakuc0012 ?? '').trim()
    const itemNo = String(r.itemno ?? r.sfakuc002 ?? '').trim()
    if (!docno || !seq || !itemNo) continue
    const k = `${docno}||${seq}||${itemNo}`
    if (!keyMap.has(k)) keyMap.set(k, { sfakuc001: docno, sfakuc0012: seq, sfakuc002: itemNo })
  }
  if (!keyMap.size) return
  try {
    const res = await queryRequisitionSchedulableQty({
      sfakucent: form.enterpriseCode || '60',
      sfakucsite: form.site || 'NBYL',
      items: [...keyMap.values()]
    })
    const list = res.data?.list ?? []
    const matchMap = new Map()
    for (const it of list) {
      const k = `${String(it.sfakuc001 ?? '').trim()}||${String(it.sfakuc0012 ?? '').trim()}||${String(it.sfakuc002 ?? '').trim()}`
      matchMap.set(k, it.reqSchedulableQty)
    }
    for (const r of scheduledList.value) {
      const docno = String(r.pmdocno ?? r.sfakuc001 ?? '').trim()
      const seq = String(r.pmseq ?? r.sfakuc0012 ?? '').trim()
      const itemNo = String(r.itemno ?? r.sfakuc002 ?? '').trim()
      if (!docno || !seq || !itemNo) continue
      const k = `${docno}||${seq}||${itemNo}`
      if (matchMap.has(k)) r.reqRemainQty = matchMap.get(k)
    }
  } catch (e) {
    // 查询失败留空，不阻断主流程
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
    setReqJson('queryUnfinishedOrders', body)
    const res = await queryUnfinishedOrders(body)
    const list = res.data?.list ?? res.data?.data?.list ?? []
    unfinishedList.value = Array.isArray(list) ? list : []
  } catch (err) {
    ElMessage.error('获取未出货订单失败: ' + (err.response?.data?.message || err.message))
    unfinishedList.value = []
  } finally {
    unfinishedLoading.value = false
  }
}

/**
 * 查询按钮：仅刷新最左侧未出货订单明细表（/queryUnfinishedOrders）。
 * 中间 BOM 树表与右侧物料计划不再由查询按钮直接获取，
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
 * 调 /queryOrderBom，结果填入中间 BOM 树表；同时按该订单号+订单序号 载入右侧已物料计划。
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
  await loadBomAndSchedule(orderNo, orderSeq)
}

/**
 * 按 订单号(xmdddocno) + 订单序号(xmddseq) 调 /queryOrderBom 载入中间 BOM 树，
 * 再为每行按品号查 /queryItemBasicInfo 补 UPPH，并同步右侧已物料计划。
 */
const loadBomAndSchedule = async (orderNo, orderSeq) => {
  treeLoading.value = true
  try {
    const res = await fetchBomTree({
      xmdddocno: orderNo,
      xmddseq: orderSeq,
      x_flag: form.hidePhantom ? 'N' : '',
      // 只展开采购件：勾选时传 '1'（后端只返回采购件并平铺）；不勾选不传（展开全部）
      imaf013: onlyPurchase.value ? '1' : ''
    })
    const rawTree = res.data?.tree ?? res.data?.data?.tree ?? []
    treeSeq = 0
    currentBomItemNo.value = '' // 重新载入 BOM 后清空选中品号，右表高亮随之取消
    bomTree.value = addTreeIds(Array.isArray(rawTree) ? rawTree : [])
    if (bomTree.value.length === 0) {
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
    // BOM 查询之后，按当前订单号 + 订单序号 查已物料计划，填入右侧表
    await loadMaterialPlan(orderNo, orderSeq)
  } catch (err) {
    ElMessage.error('获取 BOM 结构失败: ' + (err.response?.data?.message || err.message))
  } finally {
    treeLoading.value = false
  }
}

// 「只展开采购件」切换：勾选→平铺（树结构被破坏）；不勾选→树形目录展开。
// 若已有选中订单则立即按新条件重查
watch(onlyPurchase, (v) => {
  treeMode.value = !v
  // 嵌入模式下没有 BOM 表，右表由宿主页面单头驱动，避免重复加载
  if (props.embedded) return
  if (selectedOrderNo.value) {
    loadBomAndSchedule(selectedOrderNo.value, selectedOrderSeq.value)
  }
}, { immediate: true })

/**
 * 把宿主页面展开的物料行写入右表。
 * replace=true 先清空右表（自动计算用），false 追加（手动「>」用）；
 * onProgress 供进度条按批次回调，避免大批量时界面卡住。
 */
const appendRowsInternal = async (rows = [], { replace = false, onProgress = null, assignUnmatched = true } = {}) => {
  // 自动计算是全量重建，取消左表点选带来的过滤，避免只看到单个工单的结果
  if (replace) {
    filterWorkOrderNo.value = ''
    highlightWorkOrderNo.value = ''
  }
  const newKeys = replace ? new Set() : new Set(scheduledKeys.value)
  const added = []
  for (const r of rows) {
    // 去重键补工单号：同订单项次+同品号+同请购单但不同工单的行必须各自进右表（分开算），
    // 否则后展开的工单行会被这里当作重复跳过。与后端 8 列判重口径一致。
    const key = `${r.orderno ?? ''}||${r.orderseq ?? ''}||${r.itemno ?? ''}||${r.pmdocno ?? ''}||${r.pmseq ?? ''}||${woKeyOf(r)}`
    if (newKeys.has(key)) continue
    newKeys.add(key)
    added.push({ ...r, sfakucstus: r.sfakucstus ?? 'N', _isNew: true, _origin: null })
  }
  if (!added.length) return 0
  // 【性能】replace 场景下先不要写回 scheduledList：下面要按品号分批补齐 663+ 行属性，
  // 每批修改都会触发 el-table 对上千行的重渲染，浏览器会直接「页面没有响应」。
  // 改为在普通数组 added 上完成全部补齐，最后一次性赋值，只渲染一次。
  const target = replace ? added : scheduledList.value
  if (!replace) target.push(...added)
  scheduledKeys.value = newKeys
  if (!replace) {
    renumberRight()
    // 手动「>」展开的行追加在右表尾部：分页下数据变化会触发 watch 回第 1 页，
    // 这里 nextTick 等该 watch 跑完后跳到最后一页，让用户立刻看到刚展开的行
    nextTick(() => {
      rightPage.no = Math.max(1, Math.ceil(sortedRightList.value.length / rightPage.size))
    })
  }
  // 品名/规格：按料号关联 imaal_t，同料号只查一次，分批并发
  const byItem = new Map()
  for (const r of added) {
    const k = String(r.itemno ?? '').trim()
    if (!k) continue
    if (!byItem.has(k)) byItem.set(k, [])
    byItem.get(k).push(r)
  }
  const reps = [...byItem.values()].map(list => list[0])
  if (replace) {
    // 自动计算：按品号列表一次取回品名/规格/补货策略（原逐品号两次请求，上千次往返）
    await ensureItemInfoBatch(reps, onProgress)
    for (const r of added) {
      const it = String(r.itemno ?? '').trim()
      const c = itemNameCache.value[it]
      if (!c) continue
      if (!r.itemName) r.itemName = c.name || ''
      if (!r.itemSpec) r.itemSpec = c.spec || ''
      if (!r.imaf013) r.imaf013 = c.imaf013 || ''
    }
  } else {
    const NAME_CONCURRENCY = 10
    for (let i = 0; i < reps.length; i += NAME_CONCURRENCY) {
      await Promise.all(reps.slice(i, i + NAME_CONCURRENCY).map(r => ensureItemName(r)))
      if (onProgress) await onProgress({ done: Math.min(i + NAME_CONCURRENCY, reps.length), total: reps.length })
    }
  }
  for (const list of byItem.values()) {
    const rep = list[0]
    for (const r of list) {
      if (!r.itemName) r.itemName = rep.itemName || ''
      if (!r.itemSpec) r.itemSpec = rep.itemSpec || ''
      if (!r.imaf013) r.imaf013 = rep.imaf013 || ''   // 补货策略同品号相同，随品名规格一并复制
    }
  }
  if (replace) {
    // 自动计算已先清空 sfakuc_t：此刻「已排程数量」合计为 0，
    // 订单未排量 = 需求量、请购可排余量 = 请购单数量，与实时补数接口结果等价。
    // 这两个接口后端是「每个 key 一次 SQL」，全量上千行时逐条查库会超时，故直接按清空后的口径计算。
    for (const r of added) {
      r.orderUnscheduledQty = toNumOrNull(r.orderqty) ?? 0
      r.reqRemainQty = toNumOrNull(r.pmdbqty) ?? ''
    }
    await fillStockQty(target)
  } else {
    await Promise.all([fillOrderUnscheduledQty(), fillReqSchedulableQty(), fillStockQty(target)])
  }
  // 补货策略：自动计算已由批量接口带回 imaf013；手动展开仍逐品号补齐
  if (!replace) await fillMakeType(target)
  // 采购件未关联请购单的自动匹配（A→B→C→D→兜底）：
  // 手动「>」默认执行；自动计算传 assignUnmatched:false，由进度对话框里的独立任务按勾选执行。
  // 无论是否强制处理，都先标示 sfakuc020 的 Y/N。
  if (assignUnmatched) await assignUnmatchedRequisitions({ force: true, rows: target })
  else await assignUnmatchedRequisitions({ force: false, rows: target })
  if (replace) {
    scheduledList.value = target
    renumberRight()
  }
  return added.length
}

/**
 * 【增量计算】加载 sfakuc_t 现有全部行到右表（行结构复用，不再重新展开 BOM）。
 * 循环翻页直到后端 hasMore=false；第一页 replace 清空右表，后续页 append 续页。
 * 加载后的行带 _calcSnapshot 快照，供保存时跳过未变更行。返回加载总行数。
 */
const loadAllSfakucRowsForCalc = async (onProgress = null) => {
  let page = 0
  while (true) {
    const append = page > 0
    // 不带订单/工单号过滤，加载该账套据点 sfakuc_t 全部行；extra 置空避免左表高级条件收窄范围
    await loadMaterialPlan('', '', [], {}, { append, noOffset: false })
    page++
    if (onProgress) await onProgress({ done: scheduledList.value.length })
    if (!rightHasMore.value) break
    if (page > 500) break   // 保险：防止后端 hasMore 异常导致死循环
  }
  return scheduledList.value.length
}

/**
 * 【增量计算】从右表内存中删除指定工单号的行（为重新展开这些工单腾位）。
 * 同步重建 scheduledKeys 与行号。返回删除行数。
 */
const removeRowsByWorkOrders = (workOrders = []) => {
  const set = new Set(workOrders.map(w => String(w ?? '').trim()).filter(Boolean))
  if (!set.size) return 0
  const before = scheduledList.value.length
  scheduledList.value = scheduledList.value.filter(r => !set.has(String(r.sfaadocno ?? '').trim()))
  renumberRight()
  const keys = new Set()
  for (const r of scheduledList.value) {
    keys.add(`${r.orderno ?? ''}||${r.orderseq ?? ''}||${r.itemno ?? ''}||${r.pmdocno ?? ''}||${r.pmseq ?? ''}||${woKeyOf(r)}`)
  }
  scheduledKeys.value = keys
  return before - scheduledList.value.length
}

/**
 * 【增量计算】全量刷新右表所有工单的未领量(sfba016)/总应发(sfba013)/主件生产数量(sfaa012)/补货策略(imaf013)。
 * 用批量接口一次查回，避免逐工单 queryWorkOrder 的几百次往返；且 sfba016 不落库、车间实时变动，
 * 必须覆盖右表旧值，保证后续 computeAvailability 用实时未领量而非 sfakuc014 旧快照（用户风险点）。
 * 匹配键：工单号 + 品号（+ 项次兜底）。返回命中行数。
 */
const refreshUnissuedBatch = async (workOrders = [], ent = '60', site = 'NBYL', onProgress = null) => {
  const list = [...new Set(workOrders.map(w => String(w ?? '').trim()).filter(Boolean))]
  if (!list.length) return 0
  const res = await queryWorkOrderUnissuedBatch({ ent, site, workOrders: list })
  if (res.data?.success === false) throw new Error(res.data?.message || '批量查询工单未领量失败')
  const rows = res.data?.list ?? []
  if (!Array.isArray(rows) || !rows.length) return 0
  const byTwo = new Map()
  const byThree = new Map()
  for (const r of rows) {
    const wo = String(r.sfaadocno ?? '').trim()
    const it = String(r.itemno ?? '').trim()
    const sq = String(r.sfbaseq ?? '').trim()
    if (wo && it) {
      byTwo.set(`${wo}||${it}`, r)
      if (sq) byThree.set(`${wo}||${it}||${sq}`, r)
    }
  }
  let hit = 0
  for (const row of scheduledList.value) {
    const wo = String(row.sfaadocno ?? '').trim()
    if (!wo || isStockWorkOrder(wo)) continue
    const it = String(row.itemno ?? '').trim()
    if (!it) continue
    const sq = String(row.sfbaseq ?? '').trim()
    const r = (sq && byThree.get(`${wo}||${it}||${sq}`)) || byTwo.get(`${wo}||${it}`)
    if (!r) continue
    row.sfba016 = r.sfba016 ?? ''
    const oq = r.sfba013 ?? ''
    if (oq !== '') { row.sfba013 = oq; row.orderqty = oq }
    if (r.sfaa012 != null && String(r.sfaa012).trim() !== '') row.produceQty = r.sfaa012
    if (r.imaf013 != null && String(r.imaf013).trim() !== '') row.imaf013 = r.imaf013
    hit++
  }
  if (onProgress) await onProgress({ hit, total: rows.length })
  return hit
}

/**
 * 【增量计算】把左表工单优先级 sfahucseq 补到右表行。
 * 从 sfakuc_t 加载的旧行没有 sfahucseq 字段（只有落库的 sfakuc015），
 * 而 computeAvailability 的 prioOf 取 r.sfahucseq，必须补齐否则排序错乱。
 * @param {Object} woMap { 工单号: sfahucseq }
 */
const applyWoPriority = (woMap = {}) => {
  let hit = 0
  for (const row of scheduledList.value) {
    const wo = String(row.sfaadocno ?? '').trim()
    if (!wo || isStockWorkOrder(wo)) continue
    const seq = woMap[wo]
    if (seq !== undefined && seq !== null && String(seq).trim() !== '') {
      row.sfahucseq = String(seq).trim()
      hit++
    }
  }
  return hit
}

/**
 * 自动计算齐套性：在右表全部行准备好（库存总数量已补齐）、保存之前计算
 * 占用库存的优先顺序（先算者先占库存，其未领量从后面的行扣减）：
 *   1) 锁定的行（审核码 sfakucstus='Y'）最先计算，占用库存不受开工日期影响；
 *   2) 其余按开工日期（sfaa019）早的先算；
 *   3) 相同开工日期按优先级高（sfahucseq 小）先算；同优先级互不占用。
 *   未填开工日期的行排最后（不先占库存），仅被锁定行占用。
 * 对每行：M = 库存总数量 − 排在它之前的行的「工单未领量」合计（旧口径 A/B 的统一化）
 *   sfakuc017(库存可供应量) = M，且 M >= 工单未发料量(sfakuc014) 时取未发料量封顶（不超过本行需求）
 *   sfakuc018(成套数)      = sfakuc017 * sfaa012(主件生产数量) / sfba013(总应发量)，sfba013=0 不算；
 *                            结果四舍五入保留整数（套数为整数）
 *   未领量(sfakuc014) <= 0 的行已发完料，直接齐套：可供应量=0、成套数=sfba013、是否齐套='Y'，
 *   且不再占用库存供应（不参与其他行的扣减）。
 * 工单号为「库存」的行（左表库存行，未领量口径=排程数量）不套用成套数公式：
 *   成套数固定 0、是否齐套固定 'Y'；可供应量同样按 M 计算并按排程数量封顶，
 *   其占用量（排程数量）同样计入排在它之后的同料号行。
 * 2026-11-24 补充（专单专用批次库存）：
 *   品名命中 imaduc_t.imaduc001 关键字的包装物料，其库存总数量 stockQty 已由 fillStockQty
 *   按「品号 + 本行订单号」查 inag006 批次得到（订单号必须一致，'-订单项次' 后缀可不同），
 *   故这里分组键也加订单号：不同订单各自占用自己的批次库存，不跨订单互相扣减。
 *   其余物料维持按品号分组的原有口径。
 * 返回每个工单的最小成套数，供回写 sfahuc_t.sfahuc017。
 */
const computeAvailability = () => {
  const rows = scheduledList.value
  const num = (v) => {
    if (v === '' || v === null || v === undefined) return 0
    const n = Number(v)
    return isNaN(n) ? 0 : n
  }
  // 未领量：无数据返回 null，不当成 0，避免误判为「已发完」
  const unissuedOf = (r) => {
    const v = woUnissued(r)
    if (v === '' || v === null || v === undefined) return null
    const n = Number(v)
    return isNaN(n) ? null : n
  }
  const dateOf = (r) => String(r?.sfaa019 ?? '').slice(0, 10)
  const prioOf = (r) => {
    const s = String(r?.sfahucseq ?? '').trim()
    return s === '' || isNaN(Number(s)) ? Infinity : Number(s)
  }
  const lockedOf = (r) => String(r?.sfakucstus ?? '').trim().toUpperCase() === 'Y'
  // 2026-12-06：「可供应库存」与「库存」同为库存供应伪工单，成套数/齐套标志走同一专用公式
  const isStockRow = (r) => isStockWorkOrder(r?.sfaadocno)
  // 计算优先序键：锁定 → 开工日期 → 优先级；未锁定且无开工日期的行排最后
  const keyOf = (r) => {
    const locked = lockedOf(r)
    const d = dateOf(r)
    return { locked, date: locked ? (d || '') : (d || '9999-12-31'), prio: prioOf(r) }
  }
  // a 是否排在 b 之前计算（严格在前才占用 b 的库存，完全相同优先序的行互不占用）
  const computedBefore = (a, b) => {
    if (a.locked !== b.locked) return a.locked
    if (a.date !== b.date) return a.date < b.date
    return a.prio < b.prio
  }
  // 分组口径（2026-11-24 新增）：
  //   普通物料仍按「品号」共享一份库存总量，按优先序互相占用；
  //   品名命中 imaduc_t 关键字的包装物料（专单专用批次库存）改按「品号 + 订单号」分组，
  //   使不同订单各自只用自己批次的库存、互不占用；组内仍按 锁定→开工日期→优先级 顺序扣减。
  //   订单号必须完全一致，批次号后面的 '-订单项次' 已由后端 SQL 放开，不参与分组。
  const byItem = new Map()
  for (const r of rows) {
    const item = String(r.itemno ?? '').trim()
    if (!item) continue
    const key = isLotOrderItem(r)
      ? `${item}||${String(r.orderno ?? r.sfahuc004 ?? '').trim()}`
      : item
    if (!byItem.has(key)) byItem.set(key, [])
    byItem.get(key).push(r)
  }
  for (const list of byItem.values()) {
    const stock = num(list[0]?.stockQty)
    const keys = new Map(list.map(r => [r, keyOf(r)]))
    for (const r of list) {
      const myUnissued = unissuedOf(r)
      const sfba013 = num(r.orderqty)
      // 已发完料：直接齐套，可供应量 0、成套数取工单总应发量（套数四舍五入取整）
      if (myUnissued !== null && myUnissued <= 0) {
        r.availQty = 0
        r.kitQty = Math.round(sfba013)
        r.kitFlag = 'Y'
        continue
      }
      // 排在本行之前的行（锁定行 + 开工日期更早 + 相同日期优先级更高）的未领量合计
      const myKey = keys.get(r)
      let A = 0
      for (const o of list) {
        if (o === r) continue
        const ou = unissuedOf(o)
        if (ou === null || ou <= 0) continue   // 已发完 / 无未领量的行不占用库存供应
        if (!computedBefore(keys.get(o), myKey)) continue
        A += ou
      }
      let avail = stock - A
      // 库存足够时，可供应量按本行「工单未发料量(sfakuc014)」封顶，不虚增到超过需求
      if (myUnissued !== null && avail >= myUnissued) avail = myUnissued
      r.availQty = avail
      if (isStockRow(r)) {
        // 库存行（工单号='库存' / '可供应库存'）2026-11-23 新口径，只改库存行，真实工单口径不变：
        //  ① 库存可供应量 availQty 上面已按与物料完全相同的公式算好（扣更早/更高优先级的未领量，再按未领量封顶）；
        //  ② 成套数 sfakuc018 = 计算后的库存可供应量（原来是固定 0）；
        //  ③ 齐套标志 sfakuc019 = (库存可供应量 == 未领量) ? Y : N（原来是固定 Y）。
        //  因 avail 已封顶到未领量，avail<=未领量恒成立，故「相等」即代表库存足够齐套；
        //  用 1e-6 容差避免小数比较误判；未领量为空（无需求）时按不齐套 N 处理。
        r.kitQty = avail
        r.kitFlag = (myUnissued !== null && Math.abs(avail - myUnissued) < 1e-6) ? 'Y' : 'N'
        continue
      }
      const sfaa012 = num(r.produceQty)
      // 成套数四舍五入保留整数，不保留小数
      r.kitQty = sfba013 === 0 ? '' : Math.round(avail * sfaa012 / sfba013)
      r.kitFlag = (avail - num(myUnissued ?? 0) >= 0) ? 'Y' : 'N'
    }
  }
  const byWo = new Map()
  for (const r of rows) {
    const wo = String(r.sfaadocno ?? '').trim()
    if (!wo || r.kitQty === '' || r.kitQty === null || r.kitQty === undefined) continue
    const k = Number(r.kitQty)
    if (!isFinite(k)) continue
    if (!byWo.has(wo)) byWo.set(wo, k)
    else byWo.set(wo, Math.min(byWo.get(wo), k))
  }
  return [...byWo].map(([workOrderNo, kits]) => ({ workOrderNo, kits }))
}

/**
 * 按 8 列口径 (ent,site,订单号,订单序号,品号,请购单号,请购序号,工单号) 全局去重。
 * 【为什么要加工单号】数据库实物主键原只有 4 列(ent,site,请购单号,品号)，不含订单序号/请购序号/工单号。
 * 同一请购单+品号在多个订单项次、多张工单下会撞主键，后写行 INSERT 报 ORA-00001 转 UPDATE
 * 又匹配 0 行被丢弃（典型：工单 YLM109-261000065 的下阶物料被序号1 的工单抢占，整张工单无数据）。
 * 已要求 DBA 把 SFAKUC_PK 扩成上面 8 列；这里前端判重口径同步，保证多工单行都能各自落库。
 * 空工单号统一占位 '(无工单)'，与后端 saveMaterialPlan 口径一致，避免 NULL 主键。
 */
const PK_NO_WO = '(无工单)'
const woKeyOf = (r) => String(r?.sfaadocno ?? '').trim() || PK_NO_WO
const dedupeRowsByPk = (rows = []) => {
  const seen = new Set()
  const unique = []
  let merged = 0
  for (const r of rows) {
    const k = [
      form.enterpriseCode || '60', form.site || 'NBYL',
      String(r.orderno ?? '').trim(), String(r.orderseq ?? '').trim(),
      String(r.itemno ?? '').trim(), String(r.pmdocno ?? '').trim(),
      String(r.pmseq ?? '').trim(), woKeyOf(r)
    ].join('||')
    if (seen.has(k)) { merged++; continue }
    seen.add(k)
    unique.push(r)
  }
  return { unique, merged }
}

/** 自动计算：分批保存右表全部行，每批一个事务，避免一次大事务长时间持锁 */
const saveAllInBatches = async (onProgress = null, batchSize = 300, skipExistCheck = false, groupFilter = null, workOrderFilter = null, skipUnchangedCalc = false) => {
  // 与后端 /saveMaterialPlan 的 8 列主键校验对齐：这些必填列任一为空，后端会直接跳过该行
  // （工单号 sfakuc010 不在必填校验内，空值由前后端统一占位 '(无工单)'）
  const isSavable = (r) => ['orderno', 'orderseq', 'itemno', 'pmdocno', 'pmseq'].every(k => String(r?.[k] ?? '').trim())
  const { unique: allUnique, merged } = dedupeRowsByPk(scheduledList.value.filter(isSavable))
  let rows = allUnique
  // 增量计算：只保存重算工单所在的「订单号||订单序号」组（旧行已按同组删除）
  if (groupFilter) rows = rows.filter(r => groupFilter.has(`${String(r.orderno ?? '').trim()}||${String(r.orderseq ?? '').trim()}`))
  // 增量计算：按工单号集合过滤（重算工单走删旧+插新；不变工单只回写齐套结果）
  if (workOrderFilter) rows = rows.filter(r => workOrderFilter.has(String(r.sfaadocno ?? '').trim()))
  // 建议#2：增量模式下不变工单的行，若落库值（含未领量/齐套结果）与快照一致则跳过不写
  if (skipUnchangedCalc) rows = rows.filter(r => r._isNew || isCalcChanged(r))
  // 未落库行清单：多数是「按订单号+序号+品号」关联不到请购单，供计算完成后提示用户补选
  const skippedList = scheduledList.value.filter(r => !isSavable(r)).map(r => ({
    sfaadocno: String(r.sfaadocno ?? '').trim(),
    sfbaseq: String(r.sfbaseq ?? '').trim(),
    itemno: String(r.itemno ?? '').trim(),
    orderno: String(r.orderno ?? '').trim(),
    orderseq: String(r.orderseq ?? '').trim()
  }))
  const skipped = skippedList.length
  let insertCount = 0, updateCount = 0, skipCount = 0
  const savedRows = []   // 【性能】集中到最后再改 _isNew/_origin，避免每批 200 行都触发表格重渲染
  for (let i = 0; i < rows.length; i += batchSize) {
    const batch = rows.slice(i, i + batchSize)
    const res = await saveMaterialPlan({
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      orderno: '', orderseq: '',
      added: batch.map(toSfakucSaveRow),
      deleted: [],
      skipExistCheck
    })
    if (res.data?.success === false) throw new Error(res.data?.message || '保存物料计划失败')
    insertCount += Number(res.data?.insertCount ?? 0)
    updateCount += Number(res.data?.updateCount ?? 0)
    skipCount += Number(res.data?.skipCount ?? 0)
    savedRows.push(...batch)
    if (onProgress) await onProgress({ done: Math.min(i + batchSize, rows.length), total: rows.length })
  }
  for (const r of savedRows) {
    r._isNew = false
    r._origin = saveFieldsOf(r)
    r._calcSnapshot = calcSnapshotOf(r)   // 保存后刷新落库值快照，供下次增量计算对比
  }
  return { saved: rows.length, insertCount, updateCount, skipCount, skipped, skippedList, merged }
}

/** 物料齐套右表列定义（数据驱动，支持拖动排序 / 排序 / 显隐 / 冻结 / 列宽，按用户持久化） */
const rightColumnDefs = () => {
  const list = [
    { key: '项次', label: '项次', width: 40, align: 'center', numeric: true },
    { key: 'sfakucstus', label: '审核码', width: 60, align: 'center' },
    { key: 'orderno', label: '订单号', width: 125, overflow: true },
    { key: 'orderseq', label: '订单序号', width: 40, align: 'center', numeric: true },
    { key: 'sfaadocno', label: '工单号', width: 140, overflow: true },
    { key: 'sfaa019', label: '开工日期', width: 110, formatter: formatDate },
    { key: 'sfaa020', label: '完工日期', width: 110, formatter: formatDate }
  ]
  if (props.embedded) list.push({ key: 'sfbaseq', label: '工单项次', width: 70, align: 'center', numeric: true })
  list.push(
    { key: 'itemno', label: '品号', width: 95, overflow: true },
    { key: 'itemName', label: '品名', width: 160, overflow: true, tpl: 'name' },
    { key: 'itemSpec', label: '规格', width: 120, overflow: true, tpl: 'spec' },
    { key: 'imaf013', label: '补货策略', width: 80, align: 'center', formatter: formatMakeType },
    { key: 'orderqty', label: props.embedded ? '工单总应发量' : '订单需求量', width: 90, align: 'right', numeric: true, tpl: 'num' }
  )
  if (props.embedded) {
    list.push(
      { key: 'sfba016', label: '工单已发料量', width: 90, align: 'right', numeric: true, tpl: 'num' },
      { key: 'woUnissuedQty', label: '工单未发料量', width: 90, align: 'right', numeric: true, sortable: false, tpl: 'woUnissued' }
    )
  }
  list.push(
    { key: 'orderUnscheduledQty', label: '订单未排量', width: 75, align: 'right', numeric: true, tpl: 'num' }
  )
  if (props.embedded) {
    list.push(
      { key: 'stockQty', label: '库存总数量', width: 90, align: 'right', numeric: true, tpl: 'num' },
      { key: 'availQty', label: '库存可供应量', width: 95, align: 'right', numeric: true, tpl: 'num' },
      { key: 'kitQty', label: '成套数', width: 80, align: 'right', numeric: true, tpl: 'num' },
      { key: 'kitFlag', label: '是否齐套', width: 70, align: 'center' }
    )
  }
  list.push(
    { key: 'pmdocno', label: '请购单号', width: 180, tpl: 'req' },
    { key: 'pmseq', label: '请购序号', width: 45, align: 'center', numeric: true },
    { key: 'pmdnud002', label: '采购回复备注', width: 160, overflow: true },
    { key: 'sfakuc020', label: '是否关联请购单', width: 100, align: 'center', formatter: formatLinked },
    { key: 'planqty', label: '排程数量', width: 80, align: 'right', numeric: true, tpl: 'planqty' },
    { key: 'reqdate', label: '需求日期', width: 110, tpl: 'reqdate' },
    { key: 'pmdbqty', label: '请购单数量', width: 80, align: 'right', numeric: true, tpl: 'num' },
    { key: 'reqRemainQty', label: '请购单可排余量', width: 100, align: 'right', numeric: true, tpl: 'num' },
    { key: 'recvqty', label: '已收货数量', width: 80, align: 'right', numeric: true, tpl: 'num' }
  )
  return list
}

const {
  cols: rightCols,
  visibleCols: visibleRightCols,
  sortState: rightSortState,
  menu: rightColMenu,
  colVisibility: rightColVisibility,
  colFixed: rightColFixed,
  openMenu: openRightColMenu,
  closeMenu: closeRightColMenu,
  applyVisible: applyRightColVisible,
  setAllVisible: setAllRightColVisible,
  toggleFixed: toggleRightColFixed,
  setFixedSide: setRightColFixedSide,
  onHeaderResize: onRightHeaderResize,
  setSort: setRightSort,
  applySort: applyRightSort,
  resetColumns: resetRightColumns
} = useTableColumns({
  tableRef: rightTableRef,
  prefix: 'mps_material_right',
  defaultCols: rightColumnDefs,
  defaultSort: { prop: 'itemno', order: 'asc' }
})

/** 右表列头筛选（客户端）：三角菜单内用多选下拉选择该列值，兼容单选/多选 */
const {
  filters: rightFilters,
  hasFilterVal: hasRightFilterVal,
  filteredRows: filteredRightList,
  filterCount: rightFilterCount,
  distinctValues: distinctRightValues,
  setAllValues: setAllRightValues,
  clearFilter: clearRightFilter,
  clearAllFilters: clearAllRightFilters
} = useColumnFilters(displayRightList, rightCols)

/** 右表按列头排序状态展示（不改动原数组顺序） */
const sortedRightList = computed(() => applyRightSort(filteredRightList.value))

/** 右表前端分页（2026-11-24 用户口径）：与左表统一，每页默认 50 行，仅切片渲染。
 *  数据链：scheduledList(全量) → 工单过滤 displayRightList → 列筛选 filteredRightList
 *  → 排序 sortedRightList → 分页 pagedRightList；导出/项次编号/保存仍走全量，翻页不影响。 */
const rightPage = reactive({ no: 1, size: 50 })
const rightPageSizes = [50, 100, 200, 500]
const pagedRightList = computed(() => {
  const src = sortedRightList.value
  const start = (rightPage.no - 1) * rightPage.size
  return src.slice(start, start + rightPage.size)
})
// 数据/筛选/排序/删除行都会让 sortedRightList 产生新数组引用 → 回第 1 页（与请购追踪页口径一致）。
// 例外：手动「>」展开是尾部追加，在 appendRowsInternal 里 nextTick 后跳到最后一页，让用户直接看到新行。
watch(sortedRightList, () => { rightPage.no = 1 })
watch(() => rightPage.size, () => { rightPage.no = 1 })

/** 按需加载 xlsx：不导出时不下载该库，避免拖慢首屏（与项目其他组件导出口径一致） */
let xlsxMod = null
const loadXLSX = async () => {
  if (!xlsxMod) xlsxMod = await import('xlsx')
  return xlsxMod
}

/**
 * 右表导出 EXCEL：
 *  - 数据取 sortedRightList（已应用列头筛选 + 当前排序；分页只影响表格显示，导出仍是全部行），
 *    列取 visibleRightCols（跟随用户列显隐）；
 *  - 取值口径与表格渲染一致：formatter 先转显示值（日期截 10 位、补货策略/是否关联转中文），
 *    tpl=num/woUnissued 走 fmtNum 去多余小数，其余直接取 row[key]；
 *  - 数值列写数字类型，Excel 里可直接求和排序；表头加粗、列宽按表头与内容估宽。
 */
const exportRightExcel = async () => {
  const rows = sortedRightList.value
  if (!rows.length) { ElMessage.warning('右表暂无数据，无法导出'); return }
  let XLSX
  try {
    XLSX = await loadXLSX()
  } catch (e) {
    ElMessage.error('导出组件加载失败，请重试')
    return
  }
  const cols = visibleRightCols.value.filter(c => c && c.key && c.label)
  if (!cols.length) { ElMessage.warning('当前没有可见列，无法导出'); return }
  const headers = cols.map(c => c.label)
  const aoa = [headers]
  for (const r of rows) {
    aoa.push(cols.map(c => {
      let v
      if (c.formatter) v = c.formatter(r, null, r[c.key])
      else if (c.tpl === 'num') v = fmtNum(r[c.key])
      else if (c.tpl === 'woUnissued') v = fmtNum(woUnissued(r))
      else v = r[c.key]
      // 数值列保持数字类型（空值留空），便于 Excel 内计算
      if (c.numeric && v !== '' && v !== null && v !== undefined) {
        const n = Number(v)
        return isNaN(n) ? (v ?? '') : n
      }
      return v ?? ''
    }))
  }
  const ws = XLSX.utils.aoa_to_sheet(aoa)
  ws['!cols'] = headers.map((h, i) => {
    let max = String(h).length * 2
    for (let k = 1; k < Math.min(aoa.length, 200); k++) {
      const len = String(aoa[k][i] ?? '').length
      if (len > max) max = len
    }
    return { wch: Math.min(Math.max(max + 2, 8), 40) }
  })
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, '物料齐套性')
  const stamp = new Date().toISOString().slice(0, 19).replace(/[:T]/g, '')
  XLSX.writeFile(wb, `物料齐套性_${stamp}.xlsx`)
  ElMessage.success(`已导出 ${rows.length} 行 / ${cols.length} 列`)
}

/** 嵌入模式对外接口：按宿主单头条件载入物料齐套右表，并支持工单号批量查询与高亮 */
defineExpose({
  queryRight: async (cond = {}) => {
    Object.assign(form, {
      enterpriseCode: cond.enterpriseCode || form.enterpriseCode,
      site: cond.site || form.site,
      customerOrderNo: cond.customerOrderNo ?? '',
      orderSeq: cond.orderSeq ?? ''
    })
    selectedOrderNo.value = cond.customerOrderNo || ''
    selectedOrderSeq.value = cond.orderSeq || ''
    // 宿主单头的高级条件（工单号/料号/成本中心/日期/状态）一并下推，右表查询不再依赖左表工单
    await loadMaterialPlan(selectedOrderNo.value, selectedOrderSeq.value, [], cond)
  },
  save: () => onSaveSchedule(),
  /** 审核：右表勾选行审核码置 Y 并保存 */
  auditCheckedRows: () => auditCheckedRows(),
  moveToLeft: () => onMoveToLeft(),
  /** 右表「查询」来源：按左表记录的（工单号+订单号+订单序号）三键带出物料行。
   *  坑点：后端 /queryMaterialPlan 对 leftkeys 有 300 组上限（每组 3~4 个绑定变量，
   *  再多动态 SQL 会超过 Oracle 长度限制），左表记录超过 300 时会把后面的键直接丢掉。
   *  这里按 300 一组分批查，后续批用 append+noOffset 追加（每批是不同的键集合，不是同一结果集续页）。
   *  单批命中行数超过 limit(1000) 时由后端 hasMore 提示「加载更多」，与原口径一致。 */
  queryByLeftKeys: async (leftKeys = [], cond = {}) => {
    Object.assign(form, {
      // 兼容调用方传 ent 或 enterpriseCode 两种键名，避免宿主轴切换账套时库存行用错账套查不到
      enterpriseCode: cond.enterpriseCode || cond.ent || form.enterpriseCode,
      site: cond.site || form.site
    })
    selectedOrderNo.value = ''
    selectedOrderSeq.value = ''
    const KEY_BATCH = 300
    if (!leftKeys.length) {
      await loadMaterialPlan('', '', [], { ...cond, leftKeys: [] })
      return
    }
    for (let i = 0; i < leftKeys.length; i += KEY_BATCH) {
      const batch = leftKeys.slice(i, i + KEY_BATCH)
      await loadMaterialPlan('', '', [], { ...cond, leftKeys: batch },
        { append: i > 0, noOffset: i > 0 })
    }
  },
  /** 未录订单条件时：按左侧车间排程的全部工单号带出物料行 */
  queryByWorkOrders: async (workOrders = [], cond = {}) => {
    Object.assign(form, {
      enterpriseCode: cond.enterpriseCode || form.enterpriseCode,
      site: cond.site || form.site
    })
    selectedOrderNo.value = ''
    selectedOrderSeq.value = ''
    await loadMaterialPlan('', '', workOrders)
  },
  /** 左侧点选工单 → 右表只展示该工单拆分出来的物料行；传空恢复全部 */
  setHighlightWorkOrder: (no) => {
    const v = String(no ?? '').trim()
    highlightWorkOrderNo.value = v
    filterWorkOrderNo.value = v
    // 隐藏的行不应残留在勾选集合里，避免「<」/保存误操作到看不见的行
    rightSelectedRows.value = []
    rightTableRef.value?.clearSelection?.()
  },
  /** 当前过滤的工单号（空 = 未过滤） */
  getFilterWorkOrder: () => filterWorkOrderNo.value,
  /** 是否有未保存的改动（新增/编辑/待删除）：宿主点选左表行时据此避免重查丢失数据 */
  hasUnsavedRows: () => pendingDeleteList.value.length > 0 || scheduledList.value.some(r => isRowDirty(r)),
  /** 宿主页面「>」：追加展开行（不写库，保存时才落）；未关联请购单处理默认执行 */
  addRows: (rows = []) => appendRowsInternal(rows),
  /** 自动计算：清空右表后整体替换为全量展开结果；未关联处理改为独立任务，由 calc.forceUnmatched 决定 */
  replaceRows: (rows = [], onProgress = null) => appendRowsInternal(rows, { replace: true, onProgress, assignUnmatched: false }),
  /** 增量计算：追加新展开的重算工单行（不清空、不触发未关联请购单改写，与 replaceRows 口径一致） */
  addRowsForCalc: (rows = [], onProgress = null) => appendRowsInternal(rows, { replace: false, onProgress, assignUnmatched: false }),
  /** 增量计算：加载 sfakuc_t 现有全部行到右表（行结构复用，不重新展开 BOM） */
  loadAllSfakucRowsForCalc: (onProgress = null) => loadAllSfakucRowsForCalc(onProgress),
  /** 增量计算：从右表删除指定工单号的行（为重算工单腾位） */
  removeRowsByWorkOrders: (workOrders = []) => removeRowsByWorkOrders(workOrders),
  /** 增量计算：全量刷新右表所有工单的未领量 sfba016（批量接口，保证成套计算用实时值） */
  refreshUnissuedBatch: (workOrders = [], ent, site, onProgress = null) => refreshUnissuedBatch(workOrders, ent, site, onProgress),
  /** 增量计算：把左表工单优先级 sfahucseq 补到右表行 */
  applyWoPriority: (woMap = {}) => applyWoPriority(woMap),
  /** 独立任务：强制处理采购件未关联请购单（A→B→C→D→兜底）。
   *  force=false 时只标示 sfakuc020 的 Y/N、不改写请购单号/序号。
   *  返回统计 { total, stock, byReq, fallback, forced } */
  assignUnmatchedRequisitions: (opts = {}) => assignUnmatchedRequisitions(opts),
  /** 自动计算：分批保存右表全部行 */
  saveAllInBatches: (onProgress = null, batchSize = 300, skipExistCheck = false, groupFilter = null, workOrderFilter = null, skipUnchangedCalc = false) => saveAllInBatches(onProgress, batchSize, skipExistCheck, groupFilter, workOrderFilter, skipUnchangedCalc),
  /** 自动计算：算库存可供应量/成套数，并返回各工单最小成套数 */
  computeAvailability: () => computeAvailability(),
  /** 库存行（工单号='库存' / '可供应库存'）的成套数/齐套标志结果，供宿主回写 sfahuc_t 对应库存行。
   *  用 订单号+订单序号+品号 定位（库存行没有真实工单号），键与 sfahuc_t 的 sfahuc004/005/002 对应。 */
  getStockRowKits: () => scheduledList.value
    .filter(r => isStockWorkOrder(r.sfaadocno))
    .map(r => ({
      orderNo: String(r.orderno ?? '').trim(),
      orderSeq: String(r.orderseq ?? '').trim(),
      itemNo: String(r.itemno ?? '').trim(),
      kitQty: r.kitQty ?? '',
      kitFlag: r.kitFlag ?? ''
    })),
  /** 导出右表当前可见数据到 EXCEL */
  exportExcel: () => exportRightExcel()
})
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

/* 左右双表并排：左 BOM 树 + 右物料计划 */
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

/* 折叠态侧栏窄条：13px 竖条（原 26px 的一半），竖排文字 + 箭头，点击展开 */
.tables-wrap .collapsed-strip {
  flex: 0 0 13px;
  width: 13px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
  background: #f5f7fa;
  border: 1px solid #ebeef5;
  color: #909399;
  transition: background-color 0.2s, color 0.2s;
}
.tables-wrap .collapsed-strip:hover {
  background: #ecf5ff;
  color: #409eff;
}
.tables-wrap .collapsed-strip .strip-text {
  writing-mode: vertical-rl;
  font-size: 12px;
  letter-spacing: 1px;
}

.tables-wrap .right-panel {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

/* 右表分页条常驻 32px：measureTableHeight 从表格高度里扣掉这 32px，
   保证分页器在 overflow:hidden 的面板内可见（数据为空时也保持高度，避免加载前后布局跳动） */
.tables-wrap .right-panel .right-pager {
  flex: 0 0 32px;
  height: 32px;
  min-height: 32px;
  padding: 0 6px;
  border-top: 1px solid #ebeef5;
  background: #fff;
}

/* 横向滚动统一交给 Element Plus 内置的 el-scrollbar（.el-scrollbar__wrap）管理。
   切勿给 .el-table__inner-wrapper / .el-table__body-wrapper 叠加 overflow-x:auto：
   那会把这两层也变成横向滚动容器，其高度等于整张表的内容高度，原生横向滚动条
   因而落在内容最底部，必须竖向滚到底才看得见。保持默认 overflow 即可。 */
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

/* 右侧物料计划表标题行也居中、40px；表头文字过长自动换行 */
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

/* 左侧 BOM 表中：品号列（树形目录列）ddkpsj（订单可排数量）<= 0 已排完 → 浅蓝背景 */
.tables-wrap .left-panel :deep(.el-table .bom-done-cell) {
  background-color: #cfe3ff !important;
}

/* 右侧明细表：品号与中间表当前选中行相同的行 → 浅蓝背景 */
.tables-wrap .right-panel :deep(.el-table .right-hit-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 嵌入「物料计划排程」：左侧点选工单后，右表该工单的所有物料行 → 浅蓝背景（覆盖单击选中灰底） */
.tables-wrap .right-panel :deep(.el-table .right-wo-row > td.el-table__cell) {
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

/* 右侧明细表：订单可排数量为 0 的行 → 字体颜色变淡 */
.tables-wrap .right-panel :deep(.el-table .right-zero-row > td.el-table__cell) {
  color: #a8a8a8 !important;
}
/* 右侧明细表：未排完（订单可排数量 > 0）的行 → 字体加深 */
.tables-wrap .right-panel :deep(.el-table .right-active-row > td.el-table__cell) {
  color: #000000 !important;
  font-weight: 600;
}

/* 右表：鼠标单击选中的唯一行 → 灰色背景（优先级高于浅蓝命中行） */
.tables-wrap .right-panel :deep(.el-table .right-current-row.el-table__row > td.el-table__cell) {
  background-color: #e0e0e0 !important;
}

/* 左表/未出货表：单击选中的当前行 → 灰色背景（优先级高于结案蓝，最后点击的为准） */
.tree-card :deep(.el-table__body tr.current-row > td.el-table__cell),
.tree-card :deep(.el-table .current-row),
.tree-card :deep(.el-table .current-row td) {
  background-color: #e0e0e0 !important;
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

/* BOM 行列头工具区（展开/平铺按钮）：水平居中，放不下自动换行 */
.bom-head-tools {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  align-items: center;
  gap: 4px 6px;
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

.bom-head-tools .el-checkbox {
  margin-left: 0;
  white-space: nowrap;
}

/* 表头可点击切换「日期图」的标题与展开指示符 */
.bom-head-title {
  font-weight: 600;
  line-height: 1;
  padding: 0 2px;
}
.bom-head-title .date-toggle-icon {
  margin-left: 3px;
  font-size: 12px;
  color: #409eff;
}
/* 列头：列名 + 排序箭头（右键弹出列显隐/冻结菜单） */
.col-th {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  line-height: 1;
  max-width: 100%;
}
.col-th-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 2026-12-01 与物料请购追踪主表一致的单三角表头：三角右下角、白色、点开排序+值勾选 */
.hdr-inner {
  position: relative;
  display: flex;
  align-items: center;
  width: 100%;
  height: 100%;
  cursor: move;
  user-select: none;
}
.hdr-label {
  flex: 1 1 auto;
  min-width: 0;
  padding-right: 10px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hdr-auto {
  position: absolute;
  right: 0;
  bottom: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 12px;
  height: 12px;
  cursor: pointer;
  color: #fff;
  font-size: 10px;
  line-height: 1;
  text-shadow: 0 0 1px rgba(0, 0, 0, 0.35);
}
.hdr-auto:hover,
.hdr-auto.is-active { color: #fff; font-weight: 700; }
.hdr-auto-body { display: flex; flex-direction: column; gap: 6px; }
.hdr-auto-actions { display: flex; align-items: center; justify-content: space-between; }
.hdr-auto-sep { height: 1px; background: #ebeef5; margin: 2px 0; }
.hdr-auto-sub { font-size: 12px; color: #606266; }
.hdr-auto-checks { display: flex; flex-direction: column; gap: 2px; max-height: 220px; overflow-y: auto; padding: 4px 2px; }
.hdr-auto-checks .el-checkbox { height: 22px; margin-right: 0; }
.hdr-auto-foot { display: flex; justify-content: flex-end; border-top: 1px solid #ebeef5; padding-top: 6px; }
.col-filter {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  cursor: pointer;
  color: rgba(255, 255, 255, 0.65);
}
.col-filter:hover,
.col-filter.is-active {
  color: #ffd04b;
}
.col-sort {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  cursor: pointer;
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
  line-height: 1;
  user-select: none;
  transition: color 0.15s;
}
.col-sort:hover {
  color: #fff;
}
.col-sort.is-active {
  color: #fff;
}
.col-sort.is-asc,
.col-sort.is-desc {
  color: #fff;
  font-weight: 700;
}
/* 单身：所有列数据居中 */
.schedule-page :deep(.center-body-table td.el-table__cell .cell) {
  text-align: center;
}
.schedule-page :deep(.center-body-table td.el-table__cell .el-input__inner),
.schedule-page :deep(.center-body-table td.el-table__cell .el-select__selected-item),
.schedule-page :deep(.center-body-table td.el-table__cell .el-select__placeholder) {
  text-align: center;
}
</style>

<!-- 补货策略等下拉框弹出层会被 teleport 到 body，scoped 样式无法命中，需全局规则 -->
<style>
.el-select-dropdown__item {
  font-size: 12px;
}
/* 请购单号下拉：弹出层加宽，选项内以网格展示全部返回字段 */
.req-select-popper {
  min-width: 560px !important;
}
.req-select-popper .el-select-dropdown__item {
  height: auto;
  white-space: normal;
  line-height: 1.5;
  padding: 6px 12px;
}
.req-opt-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}
.req-default {
  background: #f0f9eb;
  color: #67c23a;
  border: 1px solid #c2e7b0;
  border-radius: 3px;
  padding: 0 4px;
  font-size: 11px;
}
.req-opt-type {
  margin-left: auto;
  color: #909399;
  font-size: 12px;
}
.req-opt-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 2px 12px;
  font-size: 12px;
  color: #606266;
}
</style>
