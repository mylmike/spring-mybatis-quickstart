<!--
  销售预测（模块 00102）：2026-12-06 从 DemandReview.vue（需求评审 00101）原样复制。
  差异仅两处：①权限常量改为 MODULE.SALES_FORECAST；②左表订单来源改为预测表 xmdcuc_t。
  BOM 展开 / 日期与净需求计算 / sfaluc_t 写入逻辑全部沿用需求评审，保持口径一致。
-->
<template>
  <div class="schedule-page">
    <!-- 2026-12-06：标题风格对齐主计划排程——顶部单头只留隐藏的账套/据点与全局按钮，
         查询条件和「查询/导入/导出」全部移到左侧预测明细表面板内的紧凑工具条 -->
    <el-card class="basic-card" shadow="never">
      <el-form :model="form" label-width="auto" class="basic-form">
        <div style="display: none;">
          <el-input v-model="form.enterpriseCode" />
          <el-input v-model="form.site" clearable />
        </div>
        <el-row>
          <el-col :span="24">
            <div class="form-btn-row">
              <span class="op-btns">
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleUnfinished">{{ unfinishedCollapsed ? '显示订单' : '隐藏订单' }}</el-button>
                <el-button size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" @click="toggleMiddle">{{ middleCollapsed ? '显示BOM' : '隐藏BOM' }}</el-button>
                <!-- 2026-12-07：计算前勾选「相同出货日期合并相同料号」（用户要求默认勾上，仍可手动取消）；展开后同出货日+同品号合并成一条，数量汇总、日期取最早/最晚 -->
                <el-checkbox v-model="form.mergeSameItemByShipDate" size="small" style="height: 20px; font-size: 12px;"
                  title="勾选中后：展开明细里相同出货日期且相同品号的行合并为一条（订单需求量合计/净需求合计，需求日期与预计开工取最早，预计完工取最晚）">相同出货日期合并相同料号</el-checkbox>
                <el-button type="warning" size="small" style="height: 20px; padding: 0 10px; font-size: 13px;" :disabled="!currentOrder.orderNo || calculating || treeLoading" @click="onCalculate">{{ sfalucList.length ? '重新计算' : '计算' }}</el-button>
                <!-- 2026-12-06 与主计划/物料齐套批处理同款：一键提交后台逐行计算，关闭页面也能跑完 -->
                <el-button type="success" size="small" :loading="forecastBatch.submitting" style="height: 20px; padding: 0 10px; font-size: 13px;" v-if="canFunc(MODULE.SALES_FORECAST, FUNC.EDIT)" @click="onSubmitForecastBatch">后台计算提交</el-button>
                <!-- 2026-12-07：后台进度按钮内嵌实时进度条（执行中黄/完成绿/失败红） -->
                <ProgressButton label="后台进度" :percent="forecastBatch.dialog.percent" :status="forecastBatch.dialog.status"
                  :loading="forecastBatch.submitting" @click="forecastBatch.dialog.visible = true" />
                <!-- 2026-12-06：右表专属按钮（查询/清筛选/恢复列/导出）已移到右表自己的工具条，与左表工具条风格一致 -->
              </span>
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
        <!-- 最左侧：预测订单明细表（/queryForecastOrders），工具条风格与主计划左表一致 -->
        <div v-show="!unfinishedCollapsed" class="unfinished-panel" :style="{ width: unfinishedWidth + 'px' }" @contextmenu="onTableContextMenu">
          <!-- 2026-12-06：查询条件压成两行（第1行按钮+补货策略+虚拟件；第2行单号/项次/品号/品名+两个日期区间），
               沿用 .unfinished-toolbar / .left-toolbar-row 样式；高度 56px，measureTableHeight 按 ref 实测扣减 -->
          <div class="unfinished-toolbar" ref="unfinishedToolbarRef">
            <div class="left-toolbar-row">
              <span class="source-label">预测单</span>
              <el-button type="primary" size="small" icon="Search" v-if="canFunc(MODULE.SALES_FORECAST, FUNC.QUERY)" @click="loadBomTree"
                style="height: 20px; padding: 0 6px; font-size: 12px;">查询预测</el-button>
              <!-- 模板导出（查询权限）/ Excel 导入（编辑权限，写 xmdcuc_t） -->
              <el-button size="small" plain v-if="canFunc(MODULE.SALES_FORECAST, FUNC.QUERY)" @click="onExportForecastTemplate"
                style="height: 20px; padding: 0 6px; font-size: 12px;">导出模板</el-button>
              <el-button size="small" plain v-if="canFunc(MODULE.SALES_FORECAST, FUNC.EDIT)" :loading="importingForecast" @click="forecastFileRef?.click()"
                style="height: 20px; padding: 0 6px; font-size: 12px;">导入EXCEL</el-button>
              <input ref="forecastFileRef" type="file" accept=".xlsx,.xls" style="display: none" @change="onForecastFileChange" />
              <!-- 2026-12-07 左表删除两段式：点「删除」只标记待删（前端移除），点「保存」才物理删库 -->
              <el-button size="small" type="danger" plain v-if="canFunc(MODULE.SALES_FORECAST, FUNC.EDIT)" :disabled="!forecastCheckedIds.size" @click="onMarkDeleteForecastRows"
                style="height: 20px; padding: 0 6px; font-size: 12px;">删除</el-button>
              <el-button size="small" type="success" plain v-if="canFunc(MODULE.SALES_FORECAST, FUNC.EDIT)" :loading="savingForecastDelete"
                :disabled="!forecastPendingDelete.length && !forecastPendingImport.length" @click="onSaveForecastChanges"
                style="height: 20px; padding: 0 6px; font-size: 12px;">保存<span v-if="forecastPendingDelete.length || forecastPendingImport.length">({{ forecastPendingDelete.length + forecastPendingImport.length }})</span></el-button>
              <!-- 2026-12-06 左表表头筛选持久化后，.filterCount>0 时显式提示并提供一键清除 -->
              <el-button v-if="forecastLeftHdr.filterCount" size="small" type="warning" plain style="height: 20px; padding: 0 6px; font-size: 11px;" @click="forecastLeftHdr.clearAllFilters(); Object.keys(forecastHdrValueSearch).forEach(k => (forecastHdrValueSearch[k] = ''))">清除表头筛选({{ forecastLeftHdr.filterCount }})</el-button>
              <span v-if="unfinishedQueried" class="result-count">共 {{ unfinishedDisplayList.length }} 条<span v-if="forecastCheckedIds.size"> · 已选 {{ forecastCheckedIds.size }} 行</span></span>
              <el-select v-model="form.replenishStrategy" multiple collapse-tags clearable size="small" placeholder="补货策略" style="width: 88px;">
                <el-option label="采购件" value="1" />
                <el-option label="自制件" value="2" />
                <el-option label="委外件" value="3" />
              </el-select>
              <el-checkbox v-model="form.hidePhantom" size="small" title="不展示虚拟件" style="font-size: 11px;">虚拟件</el-checkbox>
              <!-- 2026-12-06：预测单号/项次移到第一行最后，第二行留品号/品名/日期区间 -->
              <el-input v-model="form.customerOrderNo" size="small" clearable placeholder="预测单号" style="width: 75px;" @keyup.enter="loadBomTree" />
              <el-input v-model="form.orderSeq" size="small" clearable placeholder="项次" style="width: 42px;" />
            </div>
            <div class="left-toolbar-row">
              <el-input v-model="form.itemNo" size="small" clearable placeholder="品号" style="width: 130px;" @keyup.enter="loadBomTree" />
              <el-input v-model="form.productName" size="small" clearable placeholder="品名" style="width: 130px;" />
              <el-date-picker v-model="orderDateRange" type="daterange" size="small" clearable value-format="YYYY-MM-DD"
                range-separator="~" start-placeholder="开单起" end-placeholder="开单止" class="forecast-date-range" />
              <el-date-picker v-model="deliveryDateRange" type="daterange" size="small" clearable value-format="YYYY-MM-DD"
                range-separator="~" start-placeholder="交货起" end-placeholder="交货止" class="forecast-date-range" />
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
            @header-dragend="forecastLeftHdr.onResize"
            @row-contextmenu="onRowContextMenu"
            @row-click="onUnfinishedRowClick"
          >
            <!-- 2026-12-06：勾选只服务于「后台计算提交」，选中行按预测三键传给后端，不计算未勾选项 -->
            <el-table-column width="30" align="center">
              <template #header>
                <el-checkbox :model-value="allForecastChecked" @change="onToggleAllForecast" />
              </template>
              <template #default="{ row }">
                <el-checkbox
                  :model-value="forecastCheckedIds.has(forecastRowKey(row))"
                  @change="(val) => onToggleForecastRow(row, val)"
                  @click.stop
                />
              </template>
            </el-table-column>
            <!-- 2026-12-06 表头风格对齐主计划表：动态列 + Excel 式三角筛选（排序/值勾选/文本搜索）+ 右键列设置。
                 设置按用户写入 localStorage，下次打开自动恢复；筛选/排序在前端 applyTo 生效。 -->
            <el-table-column
              v-for="col in forecastLeftHdr.visibleCols.value"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              :width="col.width"
              :align="col.align || ''"
              :fixed="col.fixed"
              show-overflow-tooltip
            >
              <template #header>
                <span class="hdr-inner" @contextmenu.prevent="bomHdr.menu.show = false; forecastLeftHdr.openMenu($event)">
                  <span class="hdr-label"><span class="hdr-label-text" :data-colkey="col.key">{{ col.label }}</span></span>
                  <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                    <template #reference>
                      <span class="hdr-auto hdr-auto-plan" :class="{ 'is-active': forecastLeftHdr.hasFilterVal(forecastLeftHdr.filters[col.key]) || forecastLeftHdr.sortState.prop === col.key }" title="排序和筛选">▾</span>
                    </template>
                    <div class="hdr-auto-body">
                      <div class="hdr-auto-actions">
                        <el-button link size="small" @click="forecastLeftHdr.setSort(col.key, 'asc')">↑ 升序</el-button>
                        <el-button link size="small" @click="forecastLeftHdr.setSort(col.key, 'desc')">↓ 降序</el-button>
                        <el-button link size="small" @click="forecastLeftHdr.setSort(col.key, '')">取消排序</el-button>
                      </div>
                      <div class="hdr-auto-sep"></div>
                      <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                      <el-input :model-value="forecastHdrValueSearch[col.key]" size="small" clearable placeholder="搜索值"
                        @input="v => { forecastHdrValueSearch[col.key] = v; forecastLeftHdr.setSearchFilter(col.key, v) }" />
                      <div class="hdr-auto-checks">
                        <el-checkbox
                          :model-value="(forecastLeftHdr.distinctValues(col.key).filter(v => v.includes(forecastHdrValueSearch[col.key] || '')).length > 0) && forecastLeftHdr.distinctValues(col.key).filter(v => v.includes(forecastHdrValueSearch[col.key] || '')).every(v => (forecastLeftHdr.filters[col.key].vals || []).includes(v))"
                          @change="v => forecastLeftHdr.setAllValues(col.key, forecastLeftHdr.distinctValues(col.key).filter(x => x.includes(forecastHdrValueSearch[col.key] || '')), v)"
                        >全选</el-checkbox>
                        <el-checkbox v-for="v in forecastLeftHdr.distinctValues(col.key).filter(v => v.includes(forecastHdrValueSearch[col.key] || ''))" :key="v"
                          :model-value="(forecastLeftHdr.filters[col.key].vals || []).includes(v)"
                          @change="c => forecastLeftHdr.toggleValue(col.key, v, c)">{{ v }}</el-checkbox>
                      </div>
                      <div class="hdr-auto-foot"><el-button size="small" @click="forecastLeftHdr.clearFilter(col.key); forecastHdrValueSearch[col.key] = ''">清除筛选</el-button></div>
                    </div>
                  </el-popover>
                </span>
              </template>
              <template #default="{ row }">
                <template v-if="col.key === 'gzcbl004'">{{ formatMakeType(row, col, row[col.key]) }}</template>
                <template v-else-if="col.key === 'xmdd006'">{{ formatQty(row, col, row[col.key]) }}</template>
                <template v-else-if="col.key === 'xmdd011' || col.key === 'xmdadocdt'">{{ formatDate(row, col, row[col.key]) }}</template>
                <template v-else>{{ row[col.key] }}</template>
              </template>
            </el-table-column>
          </el-table>
          <!-- 常驻横向滚动条：与表格内部滚动同步 -->
          <div class="dr-hscroll" ref="unfinishedHScrollRef">
            <div class="dr-hscroll-inner" :style="{ width: unfinishedHScrollWidth + 'px' }"></div>
          </div>
          <!-- 2026-12-06 左表分页：默认 100 行/页；勾选/后台提交/查询勾选明细都基于全量 unfinishedDisplayList，翻页不丢勾选 -->
          <div class="forecast-pagination">
            <el-pagination
              v-model:current-page="unfinishedPage"
              :page-size="unfinishedPageSize"
              :total="unfinishedDisplayList.length"
              layout="total, prev, pager, next"
              :pager-count="5"
              background
            />
          </div>
        </div>
        <div v-if="!unfinishedCollapsed && !middleCollapsed" class="splitter" @mousedown="startDragUnfinished"></div>
        <!-- 折叠态：中间 BOM 工单表窄条，点击展开 -->
        <div v-if="middleCollapsed" class="collapsed-strip" @click="toggleMiddle" title="展开BOM工单表">
          <el-icon><ArrowRight /></el-icon>
          <span class="strip-text">BOM工单</span>
        </div>
        <div v-show="!middleCollapsed" class="left-panel" @contextmenu="onTableContextMenu">
          <!-- 2026-12-06 右表工具条：与左表工具条同款，查询按钮放在表头（不在第一栏字段上）；高度在 measureTableHeight 中实测扣减 -->
          <div class="bom-toolbar" ref="bomToolbarRef">
            <span class="source-label">BOM工单</span>
            <el-button type="primary" size="small" icon="Search" v-if="canFunc(MODULE.SALES_FORECAST, FUNC.QUERY)"
              :loading="treeLoading" title="查询勾选明细（按左表勾选行）" style="height: 20px; padding: 0 6px; font-size: 12px;"
              @click="onQueryCheckedBom">查询勾选明细</el-button>
            <!-- 2026-12-07 页面重开后按账号恢复最近一次后台查询任务，进度仍可查看（按钮内嵌实时进度条） -->
            <ProgressButton v-if="canFunc(MODULE.SALES_FORECAST, FUNC.QUERY)" label="查询进度"
              :percent="sfAsyncDialog.action === 'query' ? sfAsyncDialog.percent : 0"
              :status="sfAsyncDialog.action === 'query' ? sfAsyncDialog.status : ''"
              title="查看最近一次后台查询进度" @click="openLatestSfAsyncTask('query')" />
            <!-- 清除右表表头筛选（本地保存，不提示会以为查不到） -->
            <el-button v-if="bomHdr.filterCount" size="small" type="warning" plain style="height: 20px; padding: 0 6px; font-size: 11px;" @click="bomHdr.clearAllFilters(); Object.keys(bomHdrValueSearch).forEach(k => (bomHdrValueSearch[k] = ''))">清除表头筛选({{ bomHdr.filterCount }})</el-button>
            <el-button size="small" style="height: 20px; padding: 0 6px; font-size: 12px;" title="恢复默认列顺序/显隐/冻结/列宽" @click="bomHdr.resetToDefault()">恢复默认列</el-button>
            <el-button size="small" plain v-if="canFunc(MODULE.SALES_FORECAST, FUNC.QUERY)" style="height: 20px; padding: 0 6px; font-size: 12px;" @click="openExportBomDialog">导出EXCEL</el-button>
            <ProgressButton v-if="canFunc(MODULE.SALES_FORECAST, FUNC.QUERY)" label="导出进度"
              :percent="sfAsyncDialog.action === 'export' ? sfAsyncDialog.percent : 0"
              :status="sfAsyncDialog.action === 'export' ? sfAsyncDialog.status : ''"
              title="查看最近一次后台导出进度" @click="openLatestSfAsyncTask('export')" />
          </div>
          <el-table
            ref="tableRef"
            :key="(expandAll ? 'expand' : 'collapse') + (treeMode ? '-tree' : '-flat')"
            :data="pagedBomData"
            row-key="id"
            border
            :height="tableHeight"
            :default-expand-all="expandAll"
            highlight-current-row
            :tree-props="treeMode ? { children: 'children' } : {}"
            :cell-class-name="leftCellClassName"
            v-loading="treeLoading"
            @header-dragend="bomHdr.onResize"
            @row-contextmenu="onRowContextMenu"
          >
            <!-- 2026-12-06 右表表头风格对齐左表：动态列 + Excel 式三角筛选（排序/值勾选/文本搜索）+ 右键列设置。
                 BOM 行/勾选/行号列、formatter 列仍在 default slot 里按原口径渲染；动态日期列保持自定义表头。 -->
            <el-table-column
              v-for="col in bomHdr.visibleCols.value"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              :width="col.key === 'bom' ? bomColWidth : col.width"
              :min-width="col.minWidth"
              :align="col.align || 'left'"
              :fixed="col.fixed"
              :show-overflow-tooltip="col.overflow"
              :label-class-name="col.key === 'bom' ? 'bom-head-cell' : undefined"
            >
              <template #header>
                <span class="hdr-inner" @contextmenu.prevent.stop="forecastLeftHdr.menu.show = false; bomHdr.openMenu($event)">
                  <span class="hdr-label">
                    <span class="hdr-label-text" :data-colkey="col.key">{{ col.label }}</span>
                    <!-- BOM 行表头保留原来的展开/收起、树形/平铺按钮 -->
                    <template v-if="col.tpl === 'bom'">
                      <el-button size="small" title="展开/收起全部" @click.stop="toggleExpand">
                        <el-icon :size="14"><Expand v-if="!expandAll" /><Fold v-else /></el-icon>
                      </el-button>
                      <el-button size="small" title="树形/平铺切换" @click.stop="toggleTreeMode">
                        <el-icon :size="14"><List v-if="treeMode" /><Share v-else /></el-icon>
                      </el-button>
                    </template>
                    <el-checkbox
                      v-else-if="col.tpl === 'check'"
                      :model-value="allLeftChecked"
                      :indeterminate="someLeftChecked && !allLeftChecked"
                      @change="onToggleAllLeft"
                    />
                  </span>
                  <el-popover placement="bottom" :width="250" trigger="click" popper-class="hdr-auto-pop">
                    <template #reference>
                      <span class="hdr-auto hdr-auto-plan" :class="{ 'is-active': bomHdr.hasFilterVal(bomHdr.filters[col.key]) || bomHdr.sortState.prop === col.key }" title="排序和筛选">▾</span>
                    </template>
                    <div class="hdr-auto-body">
                      <div class="hdr-auto-actions">
                        <el-button link size="small" @click="bomHdr.setSort(col.key, 'asc')">↑ 升序</el-button>
                        <el-button link size="small" @click="bomHdr.setSort(col.key, 'desc')">↓ 降序</el-button>
                        <el-button link size="small" @click="bomHdr.setSort(col.key, '')">取消排序</el-button>
                      </div>
                      <div class="hdr-auto-sep"></div>
                      <div class="hdr-auto-sub">按此列值筛选（可多选）</div>
                      <el-input :model-value="bomHdrValueSearch[col.key]" size="small" clearable placeholder="搜索值"
                        @input="v => { bomHdrValueSearch[col.key] = v; bomHdr.setSearchFilter(col.key, v) }" />
                      <div class="hdr-auto-checks">
                        <el-checkbox
                          :model-value="(bomHdr.distinctValues(col.key).filter(v => v.includes(bomHdrValueSearch[col.key] || '')).length > 0) && bomHdr.distinctValues(col.key).filter(v => v.includes(bomHdrValueSearch[col.key] || '')).every(v => (bomHdr.filters[col.key].vals || []).includes(v))"
                          @change="v => bomHdr.setAllValues(col.key, bomHdr.distinctValues(col.key).filter(x => x.includes(bomHdrValueSearch[col.key] || '')), v)"
                        >全选</el-checkbox>
                        <el-checkbox v-for="v in bomHdr.distinctValues(col.key).filter(v => v.includes(bomHdrValueSearch[col.key] || ''))" :key="v"
                          :model-value="(bomHdr.filters[col.key].vals || []).includes(v)"
                          @change="c => bomHdr.toggleValue(col.key, v, c)">{{ v }}</el-checkbox>
                      </div>
                      <div class="hdr-auto-foot"><el-button size="small" @click="bomHdr.clearFilter(col.key); bomHdrValueSearch[col.key] = ''">清除筛选</el-button></div>
                    </div>
                  </el-popover>
                </span>
              </template>
              <template #default="{ row }">
                <template v-if="col.tpl === 'bom'">
                  <span class="item-no">{{ (row.level === 1 ? row.bmba001 : row.bmba003) || '-' }}</span>
                  <span v-if="row.bmba009" class="item-sep">/</span>
                  <span v-if="row.bmba009" class="item-seq">{{ row.bmba009 }}</span>
                  <span v-if="row.bmba010" class="item-sep">/</span>
                  <span v-if="row.bmba010" class="item-unit">{{ row.bmba010 }}</span>
                </template>
                <el-checkbox
                  v-else-if="col.tpl === 'check'"
                  :model-value="leftCheckedIds.has(row.id)"
                  @change="(val) => onToggleLeftRow(row, val)"
                />
                <span v-else-if="col.tpl === 'rowNo'">{{ rowNoOf(row) }}</span>
                <template v-else-if="col.formatter">{{ col.formatter(row, col, row[col.key]) }}</template>
                <template v-else>{{ row[col.key] }}</template>
              </template>
            </el-table-column>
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
          <!-- 常驻横向滚动条：与表格内部滚动同步 -->
          <div class="dr-hscroll" ref="bomHScrollRef">
            <div class="dr-hscroll-inner" :style="{ width: bomHScrollWidth + 'px' }"></div>
          </div>
          <!-- 2026-12-06 右表分页：默认 100 行/页；树形模式按顶层节点分页(children 保留)，平铺模式按行分页；
               sfaluc 回填/UPPH/成本中心兜底都基于全量 bomTree，翻页不影响 -->
          <div class="forecast-pagination">
            <el-pagination
              v-model:current-page="bomPage"
              :page-size="bomPageSize"
              :total="bomPageTotal"
              layout="total, prev, pager, next"
              :pager-count="5"
              background
            />
          </div>
        </div>
      </div>
    </el-card>

    <!-- 右键菜单 -->
    <div
      v-if="ctxMenu.visible"
      class="ctx-menu"
      :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
      @contextmenu.prevent
    >
      <div class="ctx-menu-item" @click="onHideUnfinished">隐藏未出货订单</div>
      <div class="ctx-menu-item" @click="onShowUnfinished">显示未出货订单</div>
    </div>

    <!-- 2026-12-06 右表列头右键菜单：与主计划/左表同款，设置自动本地保存 -->
    <div v-if="bomHdr.menu.show" class="hdr-colmenu"
      :style="{ left: bomHdr.menu.x + 'px', top: bomHdr.menu.y + 'px' }">
      <div class="hdr-colmenu-head">
        <span>显示列（取消勾选即隐藏）</span>
        <span class="hdr-colmenu-ops">
          <el-button link size="small" type="primary" @click="bomHdr.setAllVisible(true)">全选</el-button>
          <el-button link size="small" type="primary" @click="bomHdr.setAllVisible(false)">全不选</el-button>
        </span>
      </div>
      <div class="hdr-colmenu-body">
        <div v-for="c in bomHdr.cols.value" :key="c.key" class="hdr-colmenu-item">
          <el-checkbox :model-value="c.visible !== false" @change="v => bomHdr.applyVisible(c.key, v)">{{ c.label }}</el-checkbox>
          <span class="hdr-colmenu-fixed">
            <el-checkbox :model-value="!!c.fixed" title="冻结该列（默认左侧，可切换左/右）" @change="v => bomHdr.setFixed(c.key, v ? 'left' : '')">冻结</el-checkbox>
            <el-radio-group v-if="c.fixed" :model-value="c.fixed" size="small" @change="v => bomHdr.setFixed(c.key, v)">
              <el-radio-button label="left">左</el-radio-button><el-radio-button label="right">右</el-radio-button>
            </el-radio-group>
          </span>
        </div>
      </div>
      <div class="hdr-colmenu-foot">
        <el-button size="small" @click="bomHdr.resetToDefault()">恢复默认</el-button>
        <el-button size="small" type="primary" @click="bomHdr.menu.show = false">关闭</el-button>
      </div>
    </div>

    <!-- 计算进度：后端是单次请求，无真实百分比，用不确定进度条提示进行中 -->
    <div v-if="calculating" class="calc-progress-mask">
      <div class="calc-progress-card">
        <div class="calc-progress-title">正在计算销售预测结果…</div>
        <el-progress :percentage="calcPercent" :stroke-width="12" :format="() => calcPercent + '%'" />
        <div class="calc-progress-tip">展开 BOM、倒推日期与净需求，请稍候</div>
      </div>
    </div>

    <!-- 2026-12-06 右表导出字段选择：按当前可见列勾选要导出的字段，动态日期列单独一个可选项 -->
    <el-dialog v-model="bomExportDialog.visible" title="导出 BOM 明细 · 选择字段" width="520px" :close-on-click-modal="false">
      <div class="export-field-head">
        <span>共 {{ bomExportFields.length }} 个可选字段，已选 {{ bomExportSelected.length }} 个</span>
        <span>
          <el-button link size="small" type="primary" @click="bomExportSelected = bomExportFields.slice()">全选</el-button>
          <el-button link size="small" @click="bomExportSelected = []">清空</el-button>
        </span>
      </div>
      <el-checkbox-group v-model="bomExportSelected" class="export-field-grid">
        <el-checkbox v-for="f in bomExportFields" :key="f.key" :value="f.key">{{ f.label }}</el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="bomExportDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="bomExportDialog.exporting" @click="onExportBomExcel">导出</el-button>
      </template>
    </el-dialog>

    <!-- 2026-12-06 左表列头右键菜单：显示/隐藏 + 冻结左/右 + 恢复默认（与主计划表一致，自动本地保存） -->
    <div v-if="forecastLeftHdr.menu.show" class="hdr-colmenu"
      :style="{ left: forecastLeftHdr.menu.x + 'px', top: forecastLeftHdr.menu.y + 'px' }">
      <div class="hdr-colmenu-head">
        <span>显示列（取消勾选即隐藏）</span>
        <span class="hdr-colmenu-ops">
          <el-button link size="small" type="primary" @click="forecastLeftHdr.setAllVisible(true)">全选</el-button>
          <el-button link size="small" type="primary" @click="forecastLeftHdr.setAllVisible(false)">全不选</el-button>
        </span>
      </div>
      <div class="hdr-colmenu-body">
        <div v-for="c in forecastLeftHdr.cols.value" :key="c.key" class="hdr-colmenu-item">
          <el-checkbox :model-value="c.visible !== false" @change="v => forecastLeftHdr.applyVisible(c.key, v)">{{ c.label }}</el-checkbox>
          <span class="hdr-colmenu-fixed">
            <el-checkbox :model-value="!!c.fixed" title="冻结该列（默认左侧，可切换左/右）" @change="v => forecastLeftHdr.setFixed(c.key, v ? 'left' : '')">冻结</el-checkbox>
            <el-radio-group v-if="c.fixed" :model-value="c.fixed" size="small" @change="v => forecastLeftHdr.setFixed(c.key, v)">
              <el-radio-button label="left">左</el-radio-button><el-radio-button label="right">右</el-radio-button>
            </el-radio-group>
          </span>
        </div>
      </div>
      <div class="hdr-colmenu-foot">
        <el-button size="small" @click="forecastLeftHdr.resetToDefault()">恢复默认</el-button>
        <el-button size="small" type="primary" @click="forecastLeftHdr.menu.show = false">关闭</el-button>
      </div>
    </div>

    <!-- 2026-12-06 销售预测后台计算进度（与主计划/物料齐套批处理同款） -->
    <el-dialog
      v-model="forecastBatch.dialog.visible"
      title="销售预测后台计算进度"
      width="520px"
      :close-on-click-modal="false"
    >
      <el-progress :percentage="forecastBatch.dialog.percent" :status="forecastBatch.dialog.progressStatus" :stroke-width="16" />
      <p class="calc-stage">
        任务 {{ forecastBatch.dialog.taskId || '—' }} · {{ forecastBatch.dialog.stage || '等待处理' }}
        <span v-if="forecastBatch.dialog.elapsedMs" class="calc-elapsed">已用 {{ formatForecastBatchElapsed(forecastBatch.dialog.elapsedMs) }}</span>
      </p>
      <p v-if="forecastBatch.dialog.result" class="calc-summary">{{ forecastBatch.dialog.result }}</p>
      <template #footer>
        <!-- 2026-12-06：失败数 >0 才能导出错误明细，逐行给出预测三键 + 后端原始失败原因 -->
        <el-button v-if="forecastBatch.dialog.failedCount > 0" type="warning" plain :loading="forecastBatch.dialog.exportingErrors" @click="onExportForecastBatchErrors">导出错误明细</el-button>
        <el-button @click="forecastBatch.dialog.visible = false">关闭</el-button>
        <el-button v-if="forecastBatch.dialog.cancelable" :loading="forecastBatch.cancelling" @click="onCancelForecastBatch">终止任务</el-button>
      </template>
    </el-dialog>

    <!-- 2026-12-07 右表后台任务进度：查询勾选明细 / 导出EXCEL 共用 -->
    <el-dialog
      v-model="sfAsyncDialog.visible"
      :title="sfAsyncDialog.action === 'export' ? '销售预测导出后台进度' : '销售预测右表查询后台进度'"
      width="520px"
      :close-on-click-modal="false"
    >
      <el-progress :percentage="sfAsyncDialog.percent" :status="sfAsyncDialog.progressStatus" :stroke-width="16" />
      <p class="calc-stage">
        任务 {{ sfAsyncDialog.taskId || '—' }} · {{ sfAsyncDialog.stage || '等待处理' }}
        <span v-if="sfAsyncDialog.elapsedMs" class="calc-elapsed">已用 {{ formatForecastBatchElapsed(sfAsyncDialog.elapsedMs) }}</span>
      </p>
      <p v-if="sfAsyncDialog.result" class="calc-summary">{{ sfAsyncDialog.result }}</p>
      <p v-if="sfAsyncDialog.error" class="calc-summary" style="color:#f56c6c">{{ sfAsyncDialog.error }}</p>
      <template #footer>
        <el-button type="primary" @click="sfAsyncDialog.visible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref, computed, watch, onMounted, onBeforeUnmount, nextTick, h, defineComponent } from 'vue'
import { ElMessage, ElMessageBox, ElCheckbox } from 'element-plus'
import { Expand, Fold, ArrowRight, List, Share } from '@element-plus/icons-vue'
import { fetchBomTree, queryForecastOrders, importForecastExcel, deleteForecastRows, queryItemBasicInfo, calculateSfaluc, querySfaluc, queryCalculatedOrders, submitSalesForecastBatch, querySalesForecastBatchProgress, queryLatestSalesForecastBatch, cancelSalesForecastBatch, querySalesForecastBatchErrors, submitSalesForecastAsyncTask, querySalesForecastAsyncTaskProgress, queryLatestSalesForecastAsyncTask, WORK_ORDER_STATUS_MAP, TOKEN } from '../api/pendingOrders.js'
import { canFunc, MODULE, FUNC } from '../permission.js'
import ProgressButton from './ProgressButton.vue' // 2026-12-07 后台进度按钮统一带实时进度条
import { useTableHeaderPrefs } from '../composables/useTableHeaderPrefs.js' // 2026-12-06 左表/右表表头风格对齐主计划表：拖拽/排序/过滤/冻结/显隐/列宽+本地记忆

/**
 * 销售预测 Excel 模板列（2026-12-06）：
 * 模板数据页只给表头，示例写在「填写说明」页，避免用户忘记删示例行而导入假数据。
 * 表头名同时作为导入映射的第一优先级（兼容旧列名/数据库列名）。
 */
const FORECAST_EXCEL_COLS = ['项次', '品号', '预测数量', '预计交货日', '开单日期', '营运据点', '主件品号']
const FORECAST_EXCEL_NOTES = [
  ['字段', '对应数据库列', '说明'],
  ['项次', 'xmdcucseq', '必填，数字；与预测单号组成主键，同键重复导入会覆盖旧行'],
  ['品号', 'xmdcuc001', '必填'],
  ['主件品号', '不落库', '可空；上阶品号，仅计算时供采购件成本中心取它的 imae035。xmdcuc005 已改存计算后展开行数，不再保存本列'],
  ['预测数量', 'xmdcuc004', '必填，大于 0 的数字'],
  ['预计交货日', 'xmdcuc002', '必填，YYYY-MM-DD（也兼容 YYYY/MM/DD、YYYYMMDD、Excel 日期格）'],
  ['开单日期', 'xmdcuc003', '可留空，默认导入当天日期（YYYY-MM-DD）；预测单号自动 = YL + 开单日期(YYYY/MM/DD)，不用手工填'],
  ['营运据点', 'xmdcucsite', '可空，默认 NBYL'],
  ['示例', '', '1 | A001 | 100 | 2026-12-20 | 2026-12-06 | NBYL | M001（采购件才需要填）']
]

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
  salesman: '',            // 业务员 ooag11
  replenishStrategy: [], // 补货策略 imaf013（1采购件/2自制件/3委外件，多选 → 以逗号拼接，如 '1,2,3'；默认全部）
  hidePhantom: true,        // 不展示虚拟件（true → x_flag='N'，虚拟件的下阶上移到父级）
  // 2026-12-07 计算选项：展开后按「出货日期+品号」合并相同行（数量/净需求汇总，日期取最早/最晚）。
  // 2026-12-07 用户要求：工具条及后台提交确认框默认勾上；界面仍可手动取消，取消后计算/后台提交均按不合并执行。
  mergeSameItemByShipDate: true
})

/**
 * 工具条压成两行（2026-12-06）：用 daterange 代理原 start/end 两个字段，
 * 不改动 loadUnfinishedOrders 的入参口径（仍传 xmdd011_start/end、xmdadocdt_start/end）。
 */
const orderDateRange = computed({
  get: () => [form.orderDateStart || null, form.orderDateEnd || null],
  set: v => { form.orderDateStart = v?.[0] || ''; form.orderDateEnd = v?.[1] || '' }
})
const deliveryDateRange = computed({
  get: () => [form.deliveryDateStart || null, form.deliveryDateEnd || null],
  set: v => { form.deliveryDateStart = v?.[0] || ''; form.deliveryDateEnd = v?.[1] || '' }
})

/** BOM 结构树数据 */
const bomTree = ref([])
const treeLoading = ref(false)
const expandAll = ref(true)
const treeMode = ref(true)        // true=树形目录，false=平铺
const tableRef = ref(null)
const tableHeight = ref(300)
const bomToolbarRef = ref(null)   // 右表工具条高度：表格高度计算要扣掉，避免溢出面板
let treeSeq = 0   // 全局递增，不随加载复位：保证 row-key 跨刷新唯一，避免 el-table 复用旧 <tr> 导致 hover-row 灰底残留

/** sfaluc_t 计算结果（已合并到 BOM 明细表） */
const calculating = ref(false)
const calcPercent = ref(0)
let calcTimer = null
let calcStartAt = 0
const sfalucList = ref([])
/** 已计算过的订单键集合：订单号|序号，用于左表行标浅蓝底 */
const calculatedOrderKeys = ref(new Set())
/** 当前左侧选中的订单（计算入参） */
const currentOrder = reactive({ orderNo: '', orderSeq: '', itemNo: '', deliveryDate: '', parentItem: '' })

/** 销售预测左表（最左侧 /queryForecastOrders）：数据来自 xmdcuc_t，不再有订单/备单来源切换 */
const unfinishedList = ref([])
// 左表勾选项（后台计算范围）：行唯一键 = 预测单号||项次||品号；与主计划左表同款交互，勾选不触发行点击展开
const forecastCheckedIds = ref(new Set())
/**
 * 项次是 NUMBER：所有以 项次 拼键的地方统一归一化，避免后端有时给 238、有时给 '238.0'
 * 导致勾选/已计算底色对不上。空值保持空串，不当成 0。
 */
const normSeqKey = (v) => (v === '' || v === null || v === undefined) ? '' : String(Number(v))
// 2026-12-07：预测表主键是 (ent, site, seq, 预计交货日)，docno 由开单日生成不参与主键。
// 勾选键必须带交货日，否则同项次不同交货日（如 2027-01-01 / 2027-07-01）会被当同一行一起勾选/取消。
const forecastRowKey = (row) => `${row?.xmdddocno ?? ''}||${normSeqKey(row?.xmddseq)}||${row?.xmdd001 ?? ''}||${row?.xmdd011 ?? ''}`
// 表头筛选后「全选」只针对当前可见行，隐藏行不参与后台计算范围
const allForecastChecked = computed(() =>
  unfinishedDisplayList.value.length > 0 && unfinishedDisplayList.value.every(r => forecastCheckedIds.value.has(forecastRowKey(r)))
)
const onToggleAllForecast = (val) => {
  const next = new Set(forecastCheckedIds.value)
  unfinishedDisplayList.value.forEach(r => val ? next.add(forecastRowKey(r)) : next.delete(forecastRowKey(r)))
  forecastCheckedIds.value = next
}
const onToggleForecastRow = (row, val) => {
  const next = new Set(forecastCheckedIds.value)
  const k = forecastRowKey(row)
  if (val) next.add(k)
  else next.delete(k)
  forecastCheckedIds.value = next
}

/**
 * 2026-12-07 左表删除两段式：
 * 点「删除」把勾选行加入待删清单、从显示列表移除（此时数据库未动）；
 * 点「保存」才把待删清单提交后端物理删除（含 xmdcuc_t + xmdduc_t）。
 */
const forecastPendingDelete = ref([])
// 2026-12-07 两段式导入暂存：Excel 解析后全部进这里（含错误行），点「保存」才把合法行写库
const forecastPendingImport = ref([])
const savingForecastDelete = ref(false)
const onMarkDeleteForecastRows = () => {
  const selected = unfinishedDisplayList.value.filter(r => forecastCheckedIds.value.has(forecastRowKey(r)))
  if (!selected.length) {
    ElMessage.warning('请先勾选要删除的预测行')
    return
  }
  const keys = new Set(selected.map(forecastRowKey))
  // 待删清单按主键去重，重复点删除不会重复提交
  const exist = new Set(forecastPendingDelete.value.map(forecastRowKey))
  for (const r of selected) {
    const k = forecastRowKey(r)
    if (!exist.has(k)) forecastPendingDelete.value.push({ ...r })
  }
  unfinishedList.value = unfinishedList.value.filter(r => !keys.has(forecastRowKey(r)))
  forecastCheckedIds.value = new Set()
  // 若删除了当前右表对应的预测行，清空右表，避免保存前还显示已标记删除的结果
  const curKey = `${currentOrder.orderNo ?? ''}||${normSeqKey(currentOrder.orderSeq)}||${currentOrder.itemNo ?? ''}||${currentOrder.deliveryDate ?? ''}`
  if (keys.has(curKey)) {
    bomTree.value = []
    sfalucList.value = []
    currentOrder.orderNo = ''
    currentOrder.orderSeq = ''
  }
  ElMessage.info(`已标记删除 ${selected.length} 行，点「保存」才会真正从数据库删除`)
}
/**
 * 2026-12-07 两段式保存：一次提交待删 + 待导入。
 * 删除：物理删 xmdcuc_t + xmdduc_t（deleteForecastRows）。
 * 导入：暂存行「全部」提交给后端统一校验；后端逐行返回成功 clientId 与跳过原因，
 *       成功行从列表移除，不能保存的行保留、标黄并把原因写进备注列（备注只显示不落库）。
 */
const onSaveForecastChanges = async () => {
  if (!forecastPendingDelete.value.length && !forecastPendingImport.value.length) return
  savingForecastDelete.value = true
  const msgs = []
  try {
    // 1) 待删除
    if (forecastPendingDelete.value.length) {
      const delRows = forecastPendingDelete.value.map(r => ({
        site: r.xmddsite ?? form.site ?? 'NBYL',
        seq: normSeqKey(r.xmddseq),
        deliveryDate: r.xmdd011 ?? '',
        docno: r.xmdddocno ?? ''
      }))
      const res = await deleteForecastRows(form.enterpriseCode || '60', delRows)
      const data = res.data ?? {}
      if (data.success === false) throw new Error(data.message || '删除失败')
      msgs.push(`删除 ${data.deleted ?? delRows.length} 行`)
      forecastPendingDelete.value = []
    }
    // 2) 待导入：全部提交（含前端校验不过的行），由后端统一判断并逐行返回成功/跳过原因
    if (forecastPendingImport.value.length) {
      const pending = forecastPendingImport.value.slice()
      const rows = pending.map(r => ({
        clientId: r._clientId ?? '',
        seq: r._importData?.seq ?? r.xmddseq,
        itemNo: r._importData?.itemNo ?? r.xmdd001,
        qty: r._importData?.qty ?? r.xmdd006,
        deliveryDate: r._importData?.deliveryDate ?? r.xmdd011,
        orderDate: r._importData?.orderDate ?? r.xmdadocdt,
        site: r._importData?.site ?? 'NBYL',
        parentItem: r._importData?.parentItem ?? ''
      }))
      const res = await importForecastExcel(form.enterpriseCode || '60', 'NBYL', rows)
      const data = res.data ?? {}
      // 全部行被后端拒绝时 success=false，但仍带 skippedDetails：不能抛异常丢掉原因，要逐行标黄+备注
      if (data.success === false && !Array.isArray(data.skippedDetails)) {
        throw new Error(data.message || '导入写库失败')
      }
      // 后端逐行结果：跳过原因按 clientId 匹配；成功行按 clientId 从显示列表移除，
      // 不用 seq+交货日匹配，避免误删数据库中同键的旧行。
      const skipMap = new Map()
      for (const d of (data.skippedDetails ?? [])) {
        const cid = String(d.clientId ?? '')
        if (cid) skipMap.set(cid, d.reason || '不能保存（原因未知）')
      }
      const savedIds = new Set((data.savedClientIds ?? []).map(cid => String(cid)))
      const removeIds = new Set()
      for (const r of pending) {
        const cid = String(r._clientId ?? '')
        r._importPending = false
        const reason = skipMap.get(cid)
        if (reason) {
          // 不能保存：保留在列表，标黄 + 备注显示原因（备注只作显示，不写库）
          r._saveError = true
          r.importRemark = reason
        } else if (savedIds.size ? savedIds.has(cid) : !skipMap.size) {
          // 成功入库：从显示列表移除；savedClientIds 缺省时按「无跳过」兼容处理
          removeIds.add(cid)
        }
      }
      unfinishedList.value = unfinishedList.value.filter(r => !removeIds.has(String(r._clientId ?? '')))
      forecastPendingImport.value = []
      msgs.push(`入库 ${data.inserted ?? (pending.length - skipMap.size)} 行`)
      if (skipMap.size) msgs.push(`${skipMap.size} 行不能保存（已标黄并在备注显示原因）`)
      else if (data.success === false && data.message) msgs.push(data.message)
    }
    ElMessage.success(msgs.join('，') || '保存完成')
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.response?.data?.message || e.message))
  } finally {
    savingForecastDelete.value = false
  }
}
const unfinishedLoading = ref(false)
/** 是否已执行过查询（用于显示记录条数） */
const unfinishedQueried = ref(false)
/** 销售预测 Excel 导入：隐藏的 file input 与导入中状态 */
const forecastFileRef = ref(null)
const importingForecast = ref(false)
/** 左表工具条（与 MainSchedule 一致的四行紧凑条）：测量表格高度时要扣掉它 */
const unfinishedToolbarRef = ref(null)
const unfinishedTableRef = ref(null)
const unfinishedTableHeight = ref(300)
/**
 * 2026-12-06 左表表头样式对齐主计划表：顺序/显隐/冻结/列宽/排序/筛选全部由 useTableHeaderPrefs
 * 管理并按用户存 localStorage，勾选列保留在动态列之外（它只服务后台计算范围，不参与表头设置）。
 */
const DEFAULT_FORECAST_LEFT_COLS = [
  { key: 'xmdddocno', label: '预测单号', width: 140 },
  { key: 'xmddseq', label: '项次', width: 50, align: 'center', numeric: true },
  { key: 'xmdd001', label: '品号', width: 100 },
  { key: 'gzcbl004', label: '补货策略', width: 40, align: 'center' },
  { key: 'imaal003', label: '品名', width: 160 },
  { key: 'xmdd006', label: '预测数量', width: 70, align: 'right', numeric: true },
  { key: 'xmdd011', label: '预计交货日', width: 90, date: true },
  { key: 'xmdadocdt', label: '开单日期', width: 90, date: true },
  // 2026-12-06 新增：xmdcuc005 记录「计算后展开的行数」，放在左表最后一列；
  // 新列不在 localStorage 老配置里，useTableHeaderPrefs 会强制可见并插在默认顺序末尾。
  { key: 'expandedRows', label: '展开行数', width: 80, align: 'center', numeric: true },
  // 2026-12-07 导入暂存显示：错误原因写备注列，仅前端显示不落库
  { key: 'importRemark', label: '备注', width: 220, overflow: true }
]
const forecastLeftHdr = useTableHeaderPrefs({
  prefix: 'sf_forecast_left_hdr', defaults: DEFAULT_FORECAST_LEFT_COLS, tableRef: unfinishedTableRef,
  numericKeys: ['xmddseq', 'xmdd006', 'expandedRows'], dateKeys: ['xmdd011', 'xmdadocdt']
})
/** 表头筛选面板的「搜索值」输入：输入即过滤（包含匹配），值勾选与文本筛选互斥 */
const forecastHdrValueSearch = reactive({})
/** 应用表头筛选/排序后的左表数据；distinctValues 取全量源，与 Excel 自动筛选同口径 */
const unfinishedDisplayList = computed(() => forecastLeftHdr.applyTo(unfinishedList.value))
// 2026-12-06 左表分页：默认 100 行/页。勾选集合/后台提交/查询勾选明细都基于 unfinishedDisplayList 全量，
// 分页只切表格展示，翻页不丢勾选、不影响批量口径；表头筛选/排序后回第 1 页。
const unfinishedPage = ref(1)
const unfinishedPageSize = 100
const pagedUnfinishedList = computed(() => {
  const start = (unfinishedPage.value - 1) * unfinishedPageSize
  return unfinishedDisplayList.value.slice(start, start + unfinishedPageSize)
})
watch(() => [forecastLeftHdr.filterCount.value, forecastLeftHdr.sortState.prop, forecastLeftHdr.sortState.order], () => { unfinishedPage.value = 1 })
watch(unfinishedDisplayList, (list) => {
  const pages = Math.max(1, Math.ceil(list.length / unfinishedPageSize))
  if (unfinishedPage.value > pages) unfinishedPage.value = pages
})
/** 最左侧面板宽度像素值 */
const unfinishedWidth = ref(420)
const draggingUnfinished = ref(false)

/** 表格容器 ref */
const tablesWrapRef = ref(null)

/** 三表折叠：用 v-show 而非 v-if，表格实例始终挂载，保证选中态、高度测量不受影响 */
// 首次进入需求评审：显示左侧未交订单表，中间的 BOM 工单表默认收起
const unfinishedCollapsed = ref(false)
const middleCollapsed = ref(true)
const toggleUnfinished = () => { unfinishedCollapsed.value = !unfinishedCollapsed.value }
const toggleMiddle = () => { middleCollapsed.value = !middleCollapsed.value }

/** 组件卸载时清理拖拽监听，避免内存泄漏 */
onBeforeUnmount(() => {
  stopDragUnfinished()
})

/** 测量表格容器高度，绑定给 el-table 的 height，
 *  这样横向滚动条固定在可视区底部、竖向滚动时也能横向滚动 */
let ro = null
const measureTableHeight = () => {
  // 面板折叠(display:none)时容器 clientHeight 为 0，此时沿用上一次高度，
  // 避免展开瞬间表格塌陷（展开后 ResizeObserver 会再次触发并恢复正确高度）
  const apply = (targetRef, el, extra = 0) => {
    if (!el || !el.parentElement) return
    const parent = el.parentElement
    const bar = parent.querySelector(':scope > .dr-hscroll')
    // 2026-12-06 分页条：左右表面板底部各加了一行 el-pagination（40px），不扣掉会让表格溢出面板
    const pager = parent.querySelector(':scope > .forecast-pagination')
    // 2026-12-06：左表面板内有两行工具条（56px），不扣掉会让表格溢出面板
    const h = parent.clientHeight - (bar ? bar.offsetHeight : 0) - (pager ? pager.offsetHeight : 0) - extra
    if (h > 0) targetRef.value = h
  }
  // 2026-12-06 右表也有工具条了，同样按实测扣减，避免表格溢出面板
  apply(tableHeight, tableRef.value?.$el, bomToolbarRef.value?.offsetHeight || 0)
  apply(unfinishedTableHeight, unfinishedTableRef.value?.$el, unfinishedToolbarRef.value?.offsetHeight || 0)
}

/** 左表与 BOM 表底部常驻横向滚动条，与 el-table 内部滚动双向同步 */
const unfinishedHScrollRef = ref(null)
const bomHScrollRef = ref(null)
const unfinishedHScrollWidth = ref(0)
const bomHScrollWidth = ref(0)
let hscrollRO = null
let hscrollMO = null
let hscrollTimer = 0
const hscrollCleanups = []
const setupHScroll = () => {
  const targets = []
  for (const cfg of [
    { bar: unfinishedHScrollRef.value, width: unfinishedHScrollWidth },
    { bar: bomHScrollRef.value, width: bomHScrollWidth }
  ]) {
    const bar = cfg.bar
    const panel = bar?.parentElement
    if (!bar || !panel) continue
    const getWrap = () => panel.querySelector('.el-table__body-wrapper .el-scrollbar__wrap')
      || panel.querySelector('.el-scrollbar__wrap')
      || panel.querySelector('.el-table__body-wrapper')
    let syncing = false
    const measure = () => {
      const wrap = getWrap()
      cfg.width.value = wrap
        ? Math.max(0, wrap.scrollWidth - wrap.clientWidth + bar.clientWidth)
        : bar.clientWidth
    }
    const onBarScroll = () => {
      if (syncing) return
      const wrap = getWrap()
      if (!wrap) return
      syncing = true
      wrap.scrollLeft = bar.scrollLeft
      requestAnimationFrame(() => { syncing = false })
    }
    const onTableScroll = (e) => {
      if (syncing) return
      const wrap = getWrap()
      if (!wrap || (e.target !== wrap && !wrap.contains(e.target))) return
      syncing = true
      bar.scrollLeft = wrap.scrollLeft
      requestAnimationFrame(() => { syncing = false })
    }
    bar.addEventListener('scroll', onBarScroll, { passive: true })
    panel.addEventListener('scroll', onTableScroll, true)
    measure()
    targets.push({ panel, measure })
    hscrollCleanups.push(() => {
      bar.removeEventListener('scroll', onBarScroll)
      panel.removeEventListener('scroll', onTableScroll, true)
    })
  }
  const scheduleMeasure = () => {
    if (hscrollTimer) return
    hscrollTimer = setTimeout(() => {
      hscrollTimer = 0
      for (const t of targets) t.measure()
    }, 100)
  }
  hscrollRO = new ResizeObserver(scheduleMeasure)
  for (const t of targets) hscrollRO.observe(t.panel)
  hscrollMO = new MutationObserver(scheduleMeasure)
  for (const t of targets) hscrollMO.observe(t.panel, { childList: true, subtree: true })
  hscrollCleanups.push(() => {
    hscrollRO?.disconnect()
    hscrollMO?.disconnect()
    if (hscrollTimer) clearTimeout(hscrollTimer)
    hscrollRO = hscrollMO = null
  })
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
/** 最左侧面板宽度允许的最大值：容器剩余空间 */
const maxUnfinishedWidth = () => {
  const wrap = tablesWrapRef.value
  if (!wrap) return unfinishedWidth.value
  return Math.max(0, wrap.clientWidth - 6)
}

/** 左表默认宽度：按所有列宽合计（含边框/纵向滚动条），保证不出现横向滚动 */
const calcUnfinishedFitWidth = () => {
  const root = unfinishedTableRef.value?.$el
  const cols = root?.querySelectorAll('.el-table__header colgroup col') || []
  let sum = 0
  cols.forEach(c => {
    const w = parseFloat(c.getAttribute('width') || c.style.width || '')
    if (!isNaN(w)) sum += w
  })
  return sum > 0 ? Math.ceil(sum) + 16 : 890
}

/** 2026-12-06 左表列头右键菜单：点击别处自动关闭（与主计划表一致） */
const onForecastHdrMenuDocClick = (e) => {
  if (e.target?.closest?.('.hdr-colmenu')) return
  forecastLeftHdr.menu.show = false
  bomHdr.menu.show = false
}

onMounted(async () => {
  await nextTick()
  // 表头拖拽绑定：DOM 渲染后执行，设置变更由 composable 内部自动重绑
  forecastLeftHdr.bindDrag()
  bomHdr.bindDrag()
  document.addEventListener('click', onForecastHdrMenuDocClick)
  measureTableHeight()
  // 首次进入时左表按列宽合计展开
  unfinishedWidth.value = calcUnfinishedFitWidth()
  ro = new ResizeObserver(() => measureTableHeight())
  const leftParent = tableRef.value?.$el?.parentElement
  const unfParent = unfinishedTableRef.value?.$el?.parentElement
  if (leftParent) ro.observe(leftParent)
  if (unfParent) ro.observe(unfParent)
  nextTick(setupHScroll)
  // 右键菜单：点击别处 / 滚动 / Esc 均关闭
  document.addEventListener('click', closeCtxMenu)
  window.addEventListener('scroll', closeCtxMenu, true)
  document.addEventListener('keydown', onEscClose)
  // 载入已计算订单，左表对应行显示浅蓝底
  loadCalculatedOrders()
  resumeLatestForecastBatchTask()   // 页面重开恢复后台计算任务进度
})
onBeforeUnmount(() => {
  if (ro) ro.disconnect()
  for (const fn of hscrollCleanups) fn()
  hscrollCleanups.length = 0
  if (calcTimer) clearInterval(calcTimer)
  stopForecastBatchPoll()           // 离开页面必须停轮询，避免组件卸载后继续请求
  document.removeEventListener('click', onForecastHdrMenuDocClick)
  document.removeEventListener('click', closeCtxMenu)
  window.removeEventListener('scroll', closeCtxMenu, true)
  document.removeEventListener('keydown', onEscClose)
})

/**
 * 2026-12-06：右表「查询勾选明细」已取消 30 行上限，改为并发分批执行。
 * 原来直接 Promise.all 全量发请求，取消上限后勾几百行会瞬间打几百个 HTTP；这里按批（默认 12）推进，
 * 结果按入参顺序回填，既没有行数上限，也不会把浏览器/后端打爆。
 */
const BATCH_QUERY_CONCURRENCY = 12
const mapWithConcurrency = async (items, size, fn) => {
  const out = new Array(items.length)
  const limit = Math.max(1, Number(size) || BATCH_QUERY_CONCURRENCY)
  for (let i = 0; i < items.length; i += limit) {
    const batch = items.slice(i, i + limit)
    const part = await Promise.all(batch.map((item, j) => fn(item, i + j)))
    part.forEach((v, j) => { out[i + j] = v })
  }
  return out
}

/** 品号 → UPPH 缓存，避免重复请求 */
const upphCache = {}
/** 按品号调 queryItemBasicInfo 取 UPPH */
const fillUpph = async (rows) => {
  const targets = rows.filter(r => r.itemNo && r.upph === undefined)
  if (targets.length === 0) return
  // 去重：同一品号只查一次
  const itemNos = [...new Set(targets.map(r => r.itemNo))]
  // 2026-12-06：勾选行数不再限 30，品号数可能上千；同样走并发分批，避免一次性发完所有 UPPH 请求
  await mapWithConcurrency(itemNos, BATCH_QUERY_CONCURRENCY, async (imae001) => {
    if (upphCache[imae001] !== undefined) return
    try {
      const res = await queryItemBasicInfo(imae001)
      const rec = res.data?.data?.[0] ?? {}
      upphCache[imae001] = rec.UPPH ?? rec.upph ?? ''
    } catch (e) {
      upphCache[imae001] = ''
    }
  })
  targets.forEach(r => { r.upph = upphCache[r.itemNo] ?? '' })
}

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

/**
 * 2026-12-06 右表导出 Excel（字段可选）：弹窗里按当前可见列勾选要导出的字段（顺序仍按表格列顺序），
 * 动态日期列作为单独一个可选项。数据取表头筛选/排序后的全量节点（树形 children 展开），不受分页限制。
 * 用动态 import('xlsx')，与主计划/预测模板导出一致，避免进入本页就加载重库。
 */
// 导出弹窗状态：fields 为当前可选字段（可见列 + 一个「动态日期列」聚合项），selected 为勾选的 key
const bomExportDialog = reactive({ visible: false, exporting: false })
const bomExportFields = ref([])
const bomExportSelected = ref([])
const DYNAMIC_DATE_EXPORT_KEY = '__dynamic_dates__'
/**
 * 2026-12-06：导出字段选择按用户持久化到 localStorage，下次导出默认勾选上次成功导出的字段。
 * 账号取自 localStorage.userAccount（与页面其它按用户配置同口径）；保存的是字段 key 数组，
 * 读取时过滤掉当前不可选的字段（列显隐/动态日期列可能变化），全空则退回「全选当前可见列」。
 */
const bomExportFieldsStorageKey = () => `sf_forecast_bom_export_fields_${localStorage.getItem('userAccount') || ''}`
const loadBomExportSelected = () => {
  try {
    const raw = localStorage.getItem(bomExportFieldsStorageKey())
    if (!raw) return null
    const saved = JSON.parse(raw)
    return Array.isArray(saved) ? saved : null
  } catch { return null }
}
const saveBomExportSelected = () => {
  try { localStorage.setItem(bomExportFieldsStorageKey(), JSON.stringify(bomExportSelected.value)) }
  catch { /* localStorage 不可用时不影响导出 */ }
}
const openExportBomDialog = () => {
  // 2026-12-07：导出按左表勾选行重新展开全部明细，不依赖当前右表已加载的数据
  const selectedRows = unfinishedDisplayList.value.filter(r => forecastCheckedIds.value.has(forecastRowKey(r)))
  if (!selectedRows.length) {
    ElMessage.warning('请先在左侧预测明细表勾选要导出的行')
    return
  }
  const fields = bomHdr.visibleCols.value
    .filter(c => c.tpl !== 'check')
    .map(c => ({ key: c.key, label: c.label }))
  if (bomDateColumns.value.length) fields.push({ key: DYNAMIC_DATE_EXPORT_KEY, label: `动态日期列（${bomDateColumns.value.length} 天，每天计划数量）` })
  bomExportFields.value = fields
  // 优先用上次成功导出保存的选择（过滤当前不可选字段）；没有保存过或过滤后为空则默认全选
  const saved = loadBomExportSelected()
  const source = saved && saved.length ? saved : bomExportSelected.value
  const valid = source.filter(k => fields.some(f => f.key === k))
  bomExportSelected.value = valid.length ? valid : fields.map(f => f.key)
  bomExportDialog.visible = true
}

const onExportBomExcel = async () => {
  if (!bomExportSelected.value.length) {
    ElMessage.warning('请至少勾选一个要导出的字段')
    return
  }
  const selected = new Set(bomExportSelected.value)
  const exportDates = selected.has(DYNAMIC_DATE_EXPORT_KEY)
  const cols = bomHdr.visibleCols.value.filter(c => c.tpl !== 'check' && selected.has(c.key))
  const dateCols = exportDates ? bomDateColumns.value : []
  if (!cols.length && !dateCols.length) {
    ElMessage.warning('请至少勾选一个要导出的字段')
    return
  }
  // 2026-12-07 用户口径：导出左表勾选的所有行对应的展开明细。
  // 后端按勾选行重新展开 BOM + 合并计算结果，完成后前端用当前选中列生成 xlsx。
  const selectedRows = unfinishedDisplayList.value.filter(r => forecastCheckedIds.value.has(forecastRowKey(r)))
  if (!selectedRows.length) {
    ElMessage.warning('请先在左侧预测明细表勾选要导出的行')
    return
  }
  const columns = [
    ...cols.map(c => ({ key: c.key, label: c.label, tpl: c.tpl, date: !!c.date, formatter: !!c.formatter })),
    ...dateCols.map(d => ({ key: `date:${d}`, label: `${formatDateColLabel(d)}(周${weekdayOf(d)})` }))
  ]
  const rows = selectedRows.map(r => ({
    xmdddocno: r.xmdddocno ?? '',
    xmddseq: r.xmddseq ?? '',
    xmdd001: r.xmdd001 ?? '',
    xmdcucdocno: r.xmdcucdocno ?? r.xmdddocno ?? '',
    xmdcucseq: r.xmddseq ?? '',
    xmdd011: r.xmdd011 ?? '',
    parentItem: r.parentItem ?? '',
    x_flag: form.hidePhantom ? 'N' : 'Y',
    // 2026-12-07：导出与查询/计算遵循同一合并开关；后端才能按单号整单展开一次，不再逐行展开
    mergeSameItemByShipDate: form.mergeSameItemByShipDate
  }))
  // 2026-12-07：导出文件名要用预测单号；单号含 '/'，下载前统一做文件名安全替换
  const docNos = [...new Set(rows.map(r => r.xmdcucdocno || r.xmdddocno).filter(Boolean).map(v => String(v).trim()))].sort()
  bomExportDialog.exporting = true
  await submitSalesForecastAsync('export', rows, columns, { cols, dateCols, docNos })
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

/** 品号列（BOM 行）：queryOrderBom 返回的 ddkpsj（订单可排数量）<= 0 表示已排完 → 单元格变浅蓝 */
const cellClassForBomDone = ({ row }) => {
  const raw = row?.ddkpsj
  if (raw === null || raw === undefined || raw === '') return ''
  const v = Number(raw)
  return !isNaN(v) && v <= 0 ? 'bom-done-cell' : ''
}

/** 左侧 BOM 表：表格级 cell-class-name
 *  - 第 1 列（品号/树形目录列）ddkpsj <= 0 → bom-done-cell 浅蓝 */
const leftCellClassName = () => ''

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
  // el-table 的 :key 会随展开态重建 DOM，表头拖拽需重新绑定
  nextTick(() => bomHdr.bindDrag())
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

/** BOM 明细表默认列定义：与物料计划排程/请购追踪一致，支持排序、拖拽、冻结、隐藏、样式持久化 */
const defaultBomCols = () => [
  { key: 'bom', label: 'BOM 行', width: 200, tpl: 'bom' },
  { key: 'level', label: '层级', width: 35, align: 'center' },
  { key: 'check', label: '选取', width: 20, align: 'center', tpl: 'check' },
  { key: 'rowNo', label: '行号', width: 30, align: 'center', tpl: 'rowNo' },
  { key: 'ooefl003', label: '成本中心名称', width: 100, overflow: true },
  { key: 'imaal003', label: '品名', width: 160, overflow: true },
  { key: 'imaal004', label: '规格', width: 120, overflow: true },
  { key: '订单号', label: '订单号', width: 120 },
  { key: '订单序号', label: '订单序号', width: 65, align: 'center' },
  // 2026-12-06：最上层品号（对应预算结果档 xmdduc_t.xmdduc009），放在「品号」前面；
  // 后端展开时按根节点品号（预测表料号）写入节点，与本行品号 bmba003 区分开
  { key: 'xmdduc009', label: '最上层品号', width: 100, overflow: true },
  { key: 'bmba003', label: '品号', width: 95, overflow: true },
  { key: 'bmba009', label: '项序', width: 45, align: 'center' },
  { key: 'BOM用量', label: 'BOM量', width: 60, align: 'right', numeric: true, formatter: formatQty },
  { key: '实际用量', label: '实际量', width: 60, align: 'right', numeric: true, formatter: formatQty },
  { key: '订单需求用量', label: '订单需求量', width: 70, align: 'right', numeric: true, formatter: formatQty },
  // 2026-12-07 新增「单位」列：取品号主档 imaa006（后端 BOM 展开以 unit 字段带出），紧跟订单需求量
  { key: 'unit', label: '单位', width: 60, align: 'center' },
  { key: 'imaf013', label: '补货策略', width: 80, align: 'center', formatter: formatMakeType },
  { key: 'sfaa068', label: '成本中心', width: 60 },
  { key: 'xmdd011', label: '出货日期', width: 120 },
  { key: 'upph', label: 'UPPH', width: 80, align: 'right', numeric: true },
  { key: 'sfalucseq', label: '计算行号', width: 65, align: 'center' },
  { key: 'leadTime', label: '固定前置时间', width: 100, align: 'right', numeric: true },
  { key: 'sfaluc001', label: '上阶品号', width: 95, overflow: true },
  { key: 'sfaluc006', label: '计算需求日期', width: 110 },
  { key: 'sfaluc012', label: '计算预计开工', width: 110 },
  { key: 'sfaluc013', label: '计算预计完工', width: 110 },
  { key: 'stockQty', label: '预计结存量', width: 110, align: 'right', numeric: true, formatter: formatQty },
  { key: 'sfaluc016', label: '净需求数量', width: 100, align: 'right', numeric: true, formatter: formatQty }
]

/**
 * 2026-12-06 右表表头风格对齐左表/主计划表：改用 useTableHeaderPrefs 数据驱动列，
 * 拖拽换序 / 点三角排序 / Excel 式值勾选+文本筛选 / 冻结 / 显隐 / 列宽 全部按用户存 localStorage。
 * 特殊 tpl（bom 展开按钮、check 勾选、rowNo 行号）与 formatter 列在模板 default slot 里照旧渲染，
 * 动态日期列不在设置范围（其表头本身是自定义日期+周几）。
 * 旧 useTableColumns（demand_review_bom）的配置不再读取，首次使用会落在 defaultBomCols 默认状态。
 */
const bomHdr = useTableHeaderPrefs({
  prefix: 'sf_forecast_right_hdr', defaults: defaultBomCols(), tableRef,
  numericKeys: ['level', '订单序号', 'bmba009', 'BOM用量', '实际用量', '订单需求用量',
    'sfalucseq', 'leadTime', 'stockQty', 'sfaluc016', 'upph'],
  dateKeys: ['xmdd011', 'sfaluc006', 'sfaluc012', 'sfaluc013']
})
/** 右表表头筛选面板的搜索值：输入即过滤（包含匹配） */
const bomHdrValueSearch = reactive({})
/** 应用表头筛选/排序后的树形/平铺数据；树形只过滤顶层节点，children 原样保留 */
const sortedBomData = computed(() => bomHdr.applyTo(displayData.value))
// 2026-12-06 右表分页：默认 100 行/页。树形模式按「顶层节点」分页（children 跟随父节点，不切断层级）；
// 平铺模式按行分页。总数用顶层节点数，用户看到的是 100 棵 BOM/页，而不是 100 个被截断的层级片段。
const bomPage = ref(1)
const bomPageSize = 100
const bomPageTotal = computed(() => sortedBomData.value.length)
const pagedBomData = computed(() => {
  const start = (bomPage.value - 1) * bomPageSize
  return sortedBomData.value.slice(start, start + bomPageSize)
})
watch(() => [bomHdr.filterCount.value, bomHdr.sortState.prop, bomHdr.sortState.order, treeMode.value], () => { bomPage.value = 1 })
watch(bomPageTotal, (n) => {
  const pages = Math.max(1, Math.ceil(n / bomPageSize))
  if (bomPage.value > pages) bomPage.value = pages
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
  nextTick(() => bomHdr.bindDrag())
}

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

const onToggleLeftRow = (row, val) => {
  const s = new Set(leftCheckedIds.value)
  if (val) s.add(row.id)
  else s.delete(row.id)
  leftCheckedIds.value = s
}
const onToggleAllLeft = (val) => {
  const s = new Set()
  if (val) for (const r of flattenBom(bomTree.value)) s.add(r.id)
  leftCheckedIds.value = s
}

/** 最左侧未出货订单表行级 class：wpsl（未排数量）<= 0 → 浅蓝背景 */
const unfinishedRowClassName = ({ row }) => {
  const classes = []
  // 已计算过的订单行：浅蓝底（与 wpsl<=0 同色）
  const key = `${String(row?.xmdddocno ?? '').trim()}|${normSeqKey(row?.xmddseq)}`
  if (calculatedOrderKeys.value.has(key)) classes.push('calculated-row')
  const v = Number(row?.wpsl)
  if (row?.wpsl !== '' && row?.wpsl != null && !Number.isNaN(v) && v <= 0) classes.push('wpsl-zero-row')
  // 2026-12-07 两段式导入：导入时不标黄；只有「保存后仍不能保存」的行才标黄（原因写在备注列）
  // 说明：_importPending 只用于统计待保存数量，不再驱动背景色
  if (row?._saveError) classes.push('forecast-import-error-row')
  return classes.join(' ')
}

/**
 * 右键菜单：在左右明细表任意行上点右键弹出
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

/* ---- 命令 1：隐藏未出货订单（折叠为侧栏窄条，与工具栏按钮同一套状态） ---- */
const onHideUnfinished = () => {
  unfinishedCollapsed.value = true
  ElMessage.success('已隐藏未出货订单')
}

/* ---- 命令 2：显示未出货订单（按列宽合计展开，中间 BOM 表按比例同步收缩） ---- */
const onShowUnfinished = () => {
  unfinishedWidth.value = calcUnfinishedFitWidth()
  unfinishedCollapsed.value = false
  ElMessage.success('已显示未出货订单')
}

/**
 * 销售预测 Excel 模板导出（2026-12-06）：前端即时生成，数据页只给表头，
 * 填写说明页列出字段口径与示例（单号由开单日自动生成，不需要用户填）。
 * 用动态 import('xlsx')，与主计划等页面一致，避免进入本页就加载重库。
 */
const onExportForecastTemplate = async () => {
  try {
    const XLSX = await import('xlsx')
    const ws = XLSX.utils.aoa_to_sheet([FORECAST_EXCEL_COLS])
    ws['!cols'] = [{ wch: 10 }, { wch: 20 }, { wch: 12 }, { wch: 14 }, { wch: 14 }, { wch: 12 }, { wch: 20 }]
    const noteWs = XLSX.utils.aoa_to_sheet(FORECAST_EXCEL_NOTES)
    noteWs['!cols'] = [{ wch: 14 }, { wch: 16 }, { wch: 90 }]
    const wb = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(wb, ws, '预测数据')
    XLSX.utils.book_append_sheet(wb, noteWs, '填写说明')
    XLSX.writeFile(wb, '销售预测导入模板.xlsx')
    ElMessage.success('模板已导出')
  } catch (err) {
    ElMessage.error('导出模板失败: ' + (err.response?.data?.message || err.message))
  }
}

/** Excel 日期格归一化为 YYYY-MM-DD：兼容 Date 对象、YYYY/MM/DD、YYYYMMDD、Excel 序列号 */
const normalizeForecastDate = (v) => {
  if (v === null || v === undefined || v === '') return ''
  if (v instanceof Date && !Number.isNaN(v.getTime())) {
    const p = n => String(n).padStart(2, '0')
    return `${v.getFullYear()}-${p(v.getMonth() + 1)}-${p(v.getDate())}`
  }
  const s = String(v).trim()
  const m = s.match(/^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})/)
  if (m) return `${m[1]}-${String(m[2]).padStart(2, '0')}-${String(m[3]).padStart(2, '0')}`
  if (/^\d{8}$/.test(s)) return `${s.slice(0, 4)}-${s.slice(4, 6)}-${s.slice(6, 8)}`
  if (/^\d+(\.\d+)?$/.test(s)) {
    const serial = Number(s)
    if (serial > 0 && serial < 100000) {
      const d = new Date(Date.UTC(1899, 11, 30) + Math.floor(serial) * 86400000)
      const p = n => String(n).padStart(2, '0')
      return `${d.getUTCFullYear()}-${p(d.getUTCMonth() + 1)}-${p(d.getUTCDate())}`
    }
  }
  return ''
}

/** 开单日期未填时取当天（本地日期），与后端 /importForecastExcel 的兜底口径一致 */
const todayYyyyMmDd = () => {
  const d = new Date()
  const p = n => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

/**
 * Excel 列定位（2026-12-06 修复导入全表被判无效）：
 * 不能再依赖 sheet_to_json 的默认首行表头——用户文件可能在表头上方有空行/标题行，
 * 或表头带空格/BOM。改为扫描前 10 行找真正的表头，并按别名匹配列号；匹配不到时回退模板列序。
 */
const FORECAST_FIELD_ALIASES = {
  seq: ['项次', '序号', 'xmdcucseq', 'orderSeq'],
  itemNo: ['品号', '料号', 'xmdcuc001', 'itemNo'],
  qty: ['预测数量', '数量', 'xmdcuc004', 'qty'],
  deliveryDate: ['预计交货日', '预计交货日期', '交货日期', '交货日', 'xmdcuc002', 'deliveryDate'],
  orderDate: ['开单日期', '开单日', 'xmdcuc003', 'orderDate'],
  site: ['营运据点', '据点', 'xmdcucsite', 'site'],
  // 主件品号(上阶品号)：2026-12-06 采购件成本中心取它的 imae035；只随计算请求透传，不落 xmdcuc005（该列已存展开行数）
  parentItem: ['主件品号', '上阶品号', '上层料号', '主件', 'parentItem']
}
const normHeader = (v) => String(v ?? '').replace(/\uFEFF/g, '').replace(/\s+/g, '').trim()
/** 按表头找列号；找不到返回模板默认列序（项次/品号/数量/交货日/开单日/据点） */
const findForecastCol = (headers, aliases, fallback) => {
  for (const alias of aliases) {
    const idx = headers.findIndex(h => normHeader(h) === normHeader(alias))
    if (idx >= 0) return idx
  }
  return fallback
}
/** 单元格转文本：Date 直接给 YYYY-MM-DD；数字用 String 避免 11 位料号被写成科学计数法 */
const cellText = (v) => {
  if (v === null || v === undefined) return ''
  if (v instanceof Date && !Number.isNaN(v.getTime())) {
    const p = n => String(n).padStart(2, '0')
    return `${v.getFullYear()}-${p(v.getMonth() + 1)}-${p(v.getDate())}`
  }
  return String(v).replace(/\uFEFF/g, '').trim()
}

/**
 * 销售预测 Excel 导入：前端解析成 rows 后调 /importForecastExcel。
 * 重复导入按 (项次, 预测单号) 覆盖旧行；本地先做格式校验，避免明显错误也发到后端。
 */
const onForecastFileChange = async (e) => {
  const file = e.target?.files?.[0]
  if (e.target) e.target.value = '' // 允许重复选择同一文件
  if (!file) return
  importingForecast.value = true
  try {
    const XLSX = await import('xlsx')
    const buf = await file.arrayBuffer()
    const wb = XLSX.read(buf, { type: 'array', cellDates: true })
    const ws = wb.Sheets?.[wb.SheetNames?.[0]]
    if (!ws) { ElMessage.warning('Excel 中没有可读取的工作表'); return }
    // header:1 + raw:true：自己找表头行，同时拿到数字原值（避免 11 位料号被格式化成科学计数法）
    const grid = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '', raw: true, blankrows: false })
    if (!grid.length) { ElMessage.warning('Excel 没有数据行'); return }
    let headerIdx = 0
    for (let i = 0; i < Math.min(grid.length, 10); i++) {
      const texts = (grid[i] || []).map(normHeader)
      const hit = Object.values(FORECAST_FIELD_ALIASES).some(aliases =>
        aliases.some(a => texts.includes(normHeader(a))))
      if (hit) { headerIdx = i; break }
    }
    const headers = grid[headerIdx] || []
    const cols = {
      seq: findForecastCol(headers, FORECAST_FIELD_ALIASES.seq, 0),
      itemNo: findForecastCol(headers, FORECAST_FIELD_ALIASES.itemNo, 1),
      qty: findForecastCol(headers, FORECAST_FIELD_ALIASES.qty, 2),
      deliveryDate: findForecastCol(headers, FORECAST_FIELD_ALIASES.deliveryDate, 3),
      orderDate: findForecastCol(headers, FORECAST_FIELD_ALIASES.orderDate, 4),
      site: findForecastCol(headers, FORECAST_FIELD_ALIASES.site, 5),
      parentItem: findForecastCol(headers, FORECAST_FIELD_ALIASES.parentItem, 6)
    }
    console.info('[importForecastExcel] 识别表头行/列位置:', headerIdx + 1, cols, headers)

    const rows = []
    // 2026-12-07：每行生成批次内唯一 clientId，保存后后端按它逐行返回成功/跳过结果，
    // 精确匹配回暂存行（不能用 seq+交货日，避免同键旧行被误改）。
    const batchId = Date.now()
    grid.slice(headerIdx + 1).forEach((r, i) => {
      const seq = cellText(r?.[cols.seq])
      const itemNo = cellText(r?.[cols.itemNo])
      const qty = cellText(r?.[cols.qty]).replace(/,/g, '')
      const deliveryDate = normalizeForecastDate(cellText(r?.[cols.deliveryDate]))
      const rawOrderDate = cellText(r?.[cols.orderDate])
      const orderDate = normalizeForecastDate(rawOrderDate)
      // 营运据点可空：空则固定 NBYL（不取页面 form.site，避免页面值留空或被改成其它据点时影响导入）
      const site = cellText(r?.[cols.site]) || 'NBYL'
      // 主件品号(上阶品号)：采购件才需要；老模板没有该列时为空
      const parentItem = cellText(r?.[cols.parentItem])
      // 完全空行跳过（用原始值判断，别让当天日期默认值把空行变成数据行）
      if (!seq && !itemNo && !qty && !deliveryDate && !rawOrderDate) return
      const rowNo = headerIdx + i + 2 // Excel 实际行号（表头按 1 行算）
      // 2026-12-06：开单日期可空，未填时按导入当天补全（预测单号也随该日期生成）
      const finalOrderDate = orderDate || todayYyyyMmDd()
      // 2026-12-07 两段式导入：导入阶段不做本地错误标黄/备注提示，全部暂存显示；
      // 点「保存」后由后端统一校验并逐行返回不能保存的原因，再标黄并写入备注列。
      rows.push({
        seq, itemNo, qty, deliveryDate, orderDate: finalOrderDate, site, parentItem,
        _clientId: `${batchId}-${i}`,
        _sourceRowNo: rowNo
      })
    })
    if (!rows.length) { ElMessage.warning('没有可导入的数据行'); return }

    // 2026-12-07：不再导入后立即写库；把 Excel 行转换成左表显示行，全部追加到当前列表。
    // 单号此时尚未生成（后端保存时才按当日流水生成），显示用占位，备注列标明「待保存」。
    const displayRows = rows.map(r => ({
      xmdddocno: '',                 // 待保存，后端生成 YL+日期+流水
      xmdcucdocno: '',
      xmddseq: r.seq,
      xmdd001: r.itemNo,
      xmdd006: r.qty,
      undqty: r.qty,
      xmdd011: r.deliveryDate,
      xmdadocdt: r.orderDate,
      imaal003: '', gzcbl004: '', proddept: '', expandedRows: '',
      importRemark: '待保存',
      _clientId: r._clientId,
      _importPending: true,
      _importData: r
    }))
    // 同批次内按主键去重显示（项次+交货日），与后端保存口径一致
    const seen = new Set()
    const uniqueRows = displayRows.filter(r => {
      const k = `${r.xmddseq}|${r.xmdd011}`
      if (seen.has(k)) return false
      seen.add(k)
      return true
    })
    forecastPendingImport.value.push(...uniqueRows.map(r => ({ ...r, _importData: { ...r._importData } })))
    unfinishedList.value = [...unfinishedList.value, ...uniqueRows]
    unfinishedQueried.value = true
    ElMessage({
      type: 'success',
      message: `已导入 ${uniqueRows.length} 行到列表（尚未保存）；请点「保存」写入数据库，不能保存的行保存后会标黄并在备注列显示原因`,
      duration: 0,
      showClose: true
    })
  } catch (err) {
    ElMessage.error('导入预测数据失败: ' + (err.response?.data?.message || err.message))
  } finally {
    importingForecast.value = false
  }
}

/**
 * 销售预测左表（2026-12-06）：调 /queryForecastOrders 读 xmdcuc_t。
 * 单头「订单号/序号」在预测模块含义变为「预测单号/项次」，交期/开单日/品名/补货策略照旧传；
 * 业务员字段预测表没有，不再发给后端。空值不传后端（保留原需求评审的口径）。
 */
const loadUnfinishedOrders = async () => {
  unfinishedLoading.value = true
  try {
    const body = {
      token: TOKEN,
      xmddent: form.enterpriseCode || '60',
      xmddsite: form.site || 'NBYL'
    }
    if (form.customerOrderNo) body.xmdddocno = form.customerOrderNo  // 预测单号 YL+开单日
    if (form.orderSeq) body.xmddseq = form.orderSeq                  // 项次 xmdcucseq
    if (form.itemNo) body.xmdd001 = form.itemNo
    if (form.deliveryDateStart) body.xmdd011_start = form.deliveryDateStart  // 预计交货日起
    if (form.deliveryDateEnd) body.xmdd011_end = form.deliveryDateEnd
    if (form.orderDateStart) body.xmdadocdt_start = form.orderDateStart     // 开单日起
    if (form.orderDateEnd) body.xmdadocdt_end = form.orderDateEnd
    if (form.productName) body.imaal003 = form.productName
    if (form.replenishStrategy?.length) body.imaf013 = form.replenishStrategy.join(',')
    const res = await queryForecastOrders(body)
    const list = res.data?.list ?? res.data?.data?.list ?? []
    unfinishedList.value = Array.isArray(list) ? list : []
    unfinishedPage.value = 1   // 重新查询后回第 1 页，避免停在新数据不存在的高页码
    // 重查后旧勾选的行可能已不在结果里，清空避免把已消失的行提交到后台
    forecastCheckedIds.value = new Set()
  } catch (err) {
    ElMessage.error('获取预测订单失败: ' + (err.response?.data?.message || err.message))
    unfinishedList.value = []
    forecastCheckedIds.value = new Set()
  } finally {
    unfinishedLoading.value = false
    // 查询完成（含失败）后显示记录条数
    unfinishedQueried.value = true
  }
}

/**
 * 2026-12-06 右表「查询勾选明细」：默认按左表勾选的预测行批量展开 BOM 并合并 sfaluc_t 结果。
 * 后端 /batchQueryOrderBom 只支持订单源（从 xmdd_t 取数量），预测源必须走 /queryOrderBom；
 * 因此前端按勾选行调单查询再合并，调用次数 = 勾选行数。
 * 2026-12-06 用户要求去掉 30 行上限：不再拦截，改为 BATCH_QUERY_CONCURRENCY 并发分批，行数不限但请求不堆爆。
 * 合并口径与单击行 loadBomAndSchedule 完全一致（UPPH / 采购件成本中心兜底 / sfaluc 回填）。
 */
const onQueryCheckedBom = async () => {
  const rows = unfinishedDisplayList.value.filter(r => forecastCheckedIds.value.has(forecastRowKey(r)))
  if (!rows.length) {
    ElMessage.warning('请先在左侧预测明细表勾选要查询的行')
    return
  }
  // 2026-12-07：改为后台任务，前端只提交勾选行的三键/交期；BOM 展开、UPPH、计算结果合并都在后端跑，
  // 完成后任务 payload 回填右表。行数仍不限，且浏览器不用保持并发请求。
  treeLoading.value = true
  const payloadRows = rows.map(r => ({
    xmdddocno: r.xmdddocno ?? '',
    xmddseq: r.xmddseq ?? '',
    xmdd001: r.xmdd001 ?? '',
    xmdcucdocno: r.xmdcucdocno ?? r.xmdddocno ?? '',
    xmdcucseq: r.xmddseq ?? '',
    xmdd011: r.xmdd011 ?? '',
    parentItem: r.parentItem ?? '',
    x_flag: form.hidePhantom ? 'N' : 'Y',
    // 2026-12-07：一致遵循「相同出货日期合并相同料号」勾选，后台查询也按合并口径返回
    mergeSameItemByShipDate: form.mergeSameItemByShipDate
  }))
  await submitSalesForecastAsync('query', payloadRows, [], { rows })
}

/**
 * 查询按钮：仅刷新最左侧预测订单明细表（/queryForecastOrders）。
 * 中间 BOM 树表由点击最左侧预测行触发（onUnfinishedRowClick）。
 */
const loadBomTree = async () => {
  await Promise.all([loadUnfinishedOrders(), loadCalculatedOrders()])
  // 清空中间表与计算结果，等待用户选择具体订单行
  bomTree.value = []
  sfalucList.value = []
  Object.assign(currentOrder, { orderNo: '', orderSeq: '', itemNo: '', deliveryDate: '' })
}

/**
 * 点击最左侧预测行：用该行的 预测单号(xmdddocno) + 项次(xmddseq) 调 /queryOrderBom，
 * 结果填入中间 BOM 树表。预测单号由后端按 'YL'+开单日(YYYY/MM/DD) 派生。
 */
const onUnfinishedRowClick = async (row) => {
  if (!row) return
  const orderNo = row.xmdddocno || ''
  const orderSeq = row.xmddseq || ''
  if (!orderNo) {
    ElMessage.warning('该行缺少预测单号，无法查询 BOM')
    return
  }
  // 左表选中一行时，右侧 BOM 工单表自动展开显示
  middleCollapsed.value = false
  Object.assign(currentOrder, {
    orderNo,
    orderSeq,
    itemNo: row.xmdd001 ?? '',
    deliveryDate: row.xmdd011 ?? '',
    // 主件品号(上阶品号)：采购件成本中心取它的 imae035
    parentItem: row.parentItem ?? ''
  })
  await loadBomAndSchedule(orderNo, orderSeq, row.xmdd001 ?? '', row.xmdd011 ?? '')
  // 右表关联 sfaluc_t：载入该订单已保存的计算结果（未计算时为空）
  await loadSfaluc()
}

/**
 * 按 预测单号 + 项次 + 预计交货日 调 /queryOrderBom 载入中间 BOM 树，再按品号补 UPPH。
 * 2026-12-07：预测表主键是 (ent,site,seq,预计交货日)，docno 不参与主键；
 * 必须传 xmdcuc002=交货日，否则同项次不同交货日会取到错误的预测行。
 */
const loadBomAndSchedule = async (orderNo, orderSeq, itemNo = '', deliveryDate = '') => {
  treeLoading.value = true
  try {
    const bomReq = {
      xmdddocno: orderNo,
      xmddseq: orderSeq,
      // 需求评审原口径：BOM 不限制补货策略，采购件/自制件/委外件全部展开（采购件由此生成采购计划）
      x_flag: form.hidePhantom ? 'N' : ''
    }
    // 销售预测：根节点从预测表取，项次当订单序号、品号 xmdcuc001
    bomReq.xmdcucdocno = orderNo
    bomReq.xmdcucseq = orderSeq
    if (itemNo) bomReq.xmdcuc001 = itemNo
    // 2026-12-07 主键第 4 列：同项次不同交货日是不同预测行，必须带交货日定位
    if (deliveryDate) bomReq.xmdcuc002 = deliveryDate
    const res = await fetchBomTree(bomReq)
    const rawTree = res.data?.tree ?? res.data?.data?.tree ?? []
    // 注意：不再复位 treeSeq —— 若复位会让新数据的 row-key(tree-N) 与上次相同，
    // Vue 复用旧 <tr>，el-table 按下标手工添加的 hover-row 灰底残留无法清除（表现为多行发灰）
    bomTree.value = addTreeIds(Array.isArray(rawTree) ? rawTree : [])
    bomPage.value = 1   // 点左表新行后 BOM 换批，回第 1 页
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
  } catch (err) {
    ElMessage.error('获取 BOM 结构失败: ' + (err.response?.data?.message || err.message))
  } finally {
    treeLoading.value = false
  }
}

/**
 * 把 sfaluc_t 计算结果按 订单号+订单序号+上阶品号(sfaluc001)+品号(sfaluc002)
 * 合并到 BOM 树节点上，与 BOM 展开显示在同一张明细表中；
 * 虚拟件上提时降级为 订单号+订单序号+品号 匹配。
 */
const applySfalucToTree = () => {
  const index = new Map()
  const itemIndex = new Map()
  for (const r of (sfalucList.value || [])) {
    const key = [r.sfaluc004, r.sfaluc005, r.sfaluc001, r.sfaluc002].map(v => String(v ?? '').trim()).join('|')
    const itemKey = [r.sfaluc004, r.sfaluc005, r.sfaluc002].map(v => String(v ?? '').trim()).join('|')
    index.set(key, r)
    if (!itemIndex.has(itemKey)) itemIndex.set(itemKey, r)
  }
  const walk = (nodes) => {
    for (const n of nodes || []) {
      const key = [n['订单号'], n['订单序号'], n.bmba001, n.bmba003].map(v => String(v ?? '').trim()).join('|')
      const itemKey = [n['订单号'], n['订单序号'], n.bmba003].map(v => String(v ?? '').trim()).join('|')
      const calc = index.get(key) || itemIndex.get(itemKey)
      n.sfalucseq = calc?.sfalucseq ?? ''
      n.leadTime = calc?.leadTime ?? ''
      n.sfaluc001 = calc?.sfaluc001 || n.bmba001 || ''
      n.sfaluc006 = calc?.sfaluc006 ?? ''
      n.sfaluc012 = calc?.sfaluc012 ?? ''
      n.sfaluc013 = calc?.sfaluc013 ?? ''
      n.sfaluc016 = calc?.sfaluc016 ?? ''
      if (n.children?.length) walk(n.children)
    }
  }
  walk(bomTree.value)
}

/**
 * 2026-12-07 跨项次合并模式：用后端合并后的计算行生成右表平铺节点。
 * 关键口径：合并行只带计算字段（sfaluc*），UPPH/成本中心名称/品名/规格/补货策略等展示字段
 * 必须从原 BOM 树同品号节点继承（2026-12-07 用户反馈这些列全空后补齐）。
 * 做法：先按品号索引原树全部节点（含 children），合并行按品号取模板浅拷贝，再用合并后的数量/日期覆盖。
 */
const buildMergedCalcNodes = (list, treeSource = bomTree.value) => {
  // 原 BOM 树按品号建索引，保留 ooefl003/imaal003/imaal004/imaf013/sfaa068/upph/xmdduc009 等展示字段。
  // 2026-12-07：增加 treeSource 入参，导出任务可直接用后台 payload.tree 建模板，不必依赖当前右表树。
  const templateByItem = new Map()
  const indexTree = (rows) => {
    if (!Array.isArray(rows)) return
    for (const n of rows) {
      const item = n?.bmba003 || n?.bmba001 || ''
      if (item && !templateByItem.has(item)) templateByItem.set(item, n)
      if (Array.isArray(n?.children)) indexTree(n.children)
    }
  }
  indexTree(treeSource)
  return (Array.isArray(list) ? list : []).map(r => {
    const item = r.sfaluc002 ?? ''
    const tpl = templateByItem.get(item) ?? {}
    return {
      ...tpl, // 继承原树节点全部展示字段（成本中心名称/品名/规格/补货策略/成本中心/UPPH/最上层品号…）
      id: `merged-${treeSeq += 1}`,
      level: 1,
      '订单号': r.sfaluc004 ?? '',
      '订单序号': r.sfaluc005 ?? '',
      bmba001: tpl.bmba001 ?? r.sfaluc001 ?? '',
      bmba003: item,
      bmba009: '', bmba010: '',
      'BOM用量': tpl['BOM用量'] ?? 1,
      '实际用量': tpl['实际用量'] ?? 1,
      '订单需求用量': r.orderDemandQty ?? r.sfaluc016 ?? '',
      sfalucseq: r.sfalucseq ?? '',
      sfaluc001: r.sfaluc001 ?? '',
      sfaluc002: item,
      sfaluc006: r.sfaluc006 ?? '',
      sfaluc012: r.sfaluc012 ?? '',
      sfaluc013: r.sfaluc013 ?? '',
      sfaluc016: r.sfaluc016 ?? '',
      leadTime: r.leadTime ?? tpl.leadTime ?? '',
      xmdd011: r.shipDate ?? tpl.xmdd011 ?? '',
      children: []
    }
  })
}

/** 查询已计算过的订单号+序号，左表行据此标浅蓝底 */
const loadCalculatedOrders = async () => {
  try {
    const res = await queryCalculatedOrders({
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      // 2026-12-06 明细模式下后端从 xmdduc_t 取已计算预测行，不再依赖 sfaluc_t
      source: 'forecast'
    })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    const keys = new Set()
    for (const r of (Array.isArray(list) ? list : [])) {
      keys.add(`${String(r.docNo ?? '').trim()}|${normSeqKey(r.seq)}`)
    }
    calculatedOrderKeys.value = keys
  } catch (err) {
    calculatedOrderKeys.value = new Set()
  }
}

/** 读取该预测行已保存的计算结果（明细模式读 xmdduc_t，老库回退 sfaluc_t），并合并到 BOM 明细表 */
const loadSfaluc = async () => {
  if (!currentOrder.orderNo) {
    sfalucList.value = []
    applySfalucToTree()
    return
  }
  try {
    const res = await querySfaluc({
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      xmdddocno: currentOrder.orderNo,
      xmddseq: currentOrder.orderSeq,
      // 2026-12-06 明细模式下后端读 xmdduc_t 节点明细，老库缺主键时自动回退 sfaluc_t
      source: 'forecast',
      // 2026-12-07：合并明细只存一份，按单号取整单结果；不传会只按当前项次查到空
      mergeSameItemByShipDate: form.mergeSameItemByShipDate
    })
    const list = res.data?.list ?? res.data?.data?.list ?? []
    sfalucList.value = Array.isArray(list) ? list : []
  } catch (err) {
    sfalucList.value = []
    ElMessage.error('获取计算结果失败: ' + (err.response?.data?.message || err.message))
  }
  // 2026-12-07：合并结果按单号返回，不能按当前项次键回填原 BOM 树；
  // 与后台查询/导出保持一致，用合并节点平铺显示。
  if (form.mergeSameItemByShipDate && sfalucList.value.length) {
    const templateTree = bomTree.value
    bomTree.value = buildMergedCalcNodes(sfalucList.value, templateTree)
    treeMode.value = false
    bomPage.value = 1
  } else {
    applySfalucToTree()
  }
}

/** 进度条：后端单次请求无真实百分比，用平滑递增表示进行中，并保证最短展示 900ms */
const startCalcProgress = () => {
  if (calcTimer) clearInterval(calcTimer)
  calcStartAt = Date.now()
  calcPercent.value = 0
  calcTimer = setInterval(() => {
    calcPercent.value = Math.min(90, Math.round(calcPercent.value + Math.random() * 6 + 2))
  }, 120)
}
const finishCalcProgress = async () => {
  if (calcTimer) { clearInterval(calcTimer); calcTimer = null }
  calcPercent.value = 100
  const rest = 900 - (Date.now() - calcStartAt)
  if (rest > 0) await new Promise(resolve => setTimeout(resolve, rest))
  await new Promise(resolve => setTimeout(resolve, 250))
  calculating.value = false
  calcPercent.value = 0
}

/** 计算：与左表同一棵 BOM 自上而下倒推日期/净需求，结果落 sfaluc_t 并回填右表（含采购件采购计划） */
const onCalculate = async () => {
  if (!currentOrder.orderNo) {
    ElMessage.warning('请先选择左侧预测行')
    return
  }
  calculating.value = true
  startCalcProgress()
  try {
    const params = {
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      // xmdd* 三键仍复用：预测单号/项次/品号，sfaluc_t 按此存储
      xmdddocno: currentOrder.orderNo,
      xmddseq: currentOrder.orderSeq,
      xmdd001: currentOrder.itemNo,
      x_flag: form.hidePhantom ? 'N' : '',
      deliveryDate: currentOrder.deliveryDate,
      // 2026-12-07：计算选项——同出货日+同品号合并为一条
      mergeSameItemByShipDate: form.mergeSameItemByShipDate,
      // 销售预测固定走 forecast 分支，后端从 xmdcuc_t 取数量(xmdcuc004)与根节点
      source: 'forecast',
      xmdcucdocno: currentOrder.orderNo,
      xmdcucseq: currentOrder.orderSeq,
      xmdcuc001: currentOrder.itemNo,
      // 主件品号(上阶品号)：采购件成本中心按它的 imae035 取
      parentItem: currentOrder.parentItem || ''
    }
    const res = await calculateSfaluc(params)
    if (res.data?.success === false) {
      ElMessage.error(res.data?.message || '计算失败')
      return
    }
    const list = res.data?.list ?? res.data?.data?.list ?? []
    sfalucList.value = Array.isArray(list) ? list : []
    // 2026-12-07 跨项次合并模式：右表直接用合并后的行展示，不再套原 BOM 树（避免同品号多行空白）
    if (form.mergeSameItemByShipDate && sfalucList.value.length) {
      bomTree.value = buildMergedCalcNodes(sfalucList.value)
      treeMode.value = false
      bomPage.value = 1
    } else {
      applySfalucToTree()
    }
    // 2026-12-06 计算后左表即时回显展开行数（后端已写 xmdcuc_t.xmdcuc005）：
    // 用三键定位刚计算的那一行，避免为了看行数再点一次查询；obj 是响应式代理，改属性即触发重绘。
    const expandedRows = Number(res.data?.expandedRows ?? res.data?.data?.expandedRows ?? 0)
    const calcRowKey = forecastRowKey({
      xmdddocno: currentOrder.orderNo, xmddseq: currentOrder.orderSeq, xmdd001: currentOrder.itemNo
    })
    const calcRow = unfinishedList.value.find(r => forecastRowKey(r) === calcRowKey)
    if (calcRow) calcRow.expandedRows = expandedRows
    // 立即把该订单标为已计算，左表对应行变浅蓝
    const key = `${String(currentOrder.orderNo).trim()}|${normSeqKey(currentOrder.orderSeq)}`
    if (!calculatedOrderKeys.value.has(key)) {
      const keys = new Set(calculatedOrderKeys.value)
      keys.add(key)
      calculatedOrderKeys.value = keys
    }
    const deleted = Number(res.data?.deleted ?? res.data?.data?.deleted ?? 0)
    ElMessage.success(deleted > 0
      ? `已清空上次 ${deleted} 条结果，重新计算完成`
      : '计算完成，结果已写入 sfaluc_t')
  } catch (err) {
    ElMessage.error('计算失败: ' + (err.response?.data?.message || err.message))
  } finally {
    await finishCalcProgress()
  }
}

// ===== 2026-12-06 销售预测后台计算：与主计划/物料齐套批处理同款提交 + 进度轮询 + 协作式终止 =====
// 范围是当前账套/据点的全部预测行（后端按 ent+site 查 xmdcuc_t），不需要左表勾选；
// 每行复用 /calculateSfaluc 原口径，浏览器关掉也能跑完，页面重开按账号恢复任务。
const forecastBatch = reactive({
  submitting: false, cancelling: false,
  dialog: {
    visible: false, taskId: '', progress: 0, status: '', stage: '', result: '',
    totalCount: 0, successCount: 0, failedCount: 0, exportingErrors: false,
    elapsedMs: 0, cancelable: false, percent: 0, progressStatus: undefined
  }
})
let forecastBatchPollTimer = null
const forecastCurrentUser = () => localStorage.getItem('userAccount') || ''
const forecastCurrentName = () => {
  try { return localStorage.getItem('USER_NAME') || JSON.parse(localStorage.getItem('deptInfo') || '{}').userName || forecastCurrentUser() }
  catch { return forecastCurrentUser() }
}
const formatForecastBatchElapsed = (ms) => {
  const sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000))
  return sec < 60 ? `${sec} 秒` : `${Math.floor(sec / 60)} 分 ${sec % 60} 秒`
}
const applyForecastBatchData = (d) => {
  const box = forecastBatch.dialog
  box.taskId = d.taskId || box.taskId
  box.progress = Number(d.progress ?? 0)
  box.status = d.status || ''
  box.stage = d.stage || ''
  box.result = d.result || ''
  // 2026-12-06：后端逐行累计的计数，直接决定「导出错误明细」按钮是否出现
  box.totalCount = Number(d.totalCount ?? 0)
  box.successCount = Number(d.successCount ?? 0)
  box.failedCount = Number(d.failedCount ?? 0)
  box.elapsedMs = Number(d.elapsedMs ?? 0)
  box.cancelable = !!d.cancelable
  if (box.status === 'cancelled' || box.status === 'failed') {
    box.percent = 100; box.progressStatus = 'exception'
  } else {
    box.percent = box.progress; box.progressStatus = box.status === 'done' ? 'success' : undefined
  }
}
/**
 * 2026-12-06 后台计算失败明细导出：按任务号取后端逐行记录的预测三键 + 原始失败原因，
 * 前端动态 import('xlsx') 生成 Excel（与右表导出同款，不引入后端 Excel 依赖）。
 * 旧任务/服务重启后内存台账已清空，后端返回空数组时明确提示重跑，不生成空文件误导用户。
 */
const onExportForecastBatchErrors = async () => {
  const box = forecastBatch.dialog
  if (!box.taskId) {
    ElMessage.warning('当前没有可导出的后台计算任务')
    return
  }
  box.exportingErrors = true
  try {
    const res = await querySalesForecastBatchErrors({ taskId: box.taskId, userid: forecastCurrentUser() })
    const d = res.data || {}
    if (d.success === false) {
      ElMessage.error(d.message || '查询失败明细失败')
      return
    }
    const errors = Array.isArray(d.errors) ? d.errors : []
    if (!errors.length) {
      ElMessage.warning('该任务未保留失败明细（服务重启或旧版本任务），请重新提交后台计算后再导出')
      return
    }
    const XLSX = await import('xlsx')
    const header = ['任务号', '行号', '预测单号', '项次', '品号', '失败类型', '失败原因', '发生时间']
    const aoa = [header, ...errors.map(e => [
      box.taskId, e.lineNo, e.docNo, e.seq, e.item, e.type, e.reason, e.time
    ])]
    const ws = XLSX.utils.aoa_to_sheet(aoa)
    ws['!cols'] = header.map((h, i) => ({ wch: i === 6 ? 60 : Math.max(10, Math.min(24, h.length * 2 + 6)) }))
    const wb = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(wb, ws, '计算失败明细')
    XLSX.writeFile(wb, `销售预测计算错误_${box.taskId}.xlsx`)
    ElMessage.success(`已导出失败明细 ${errors.length} 行`)
  } catch (err) {
    ElMessage.error('导出失败明细失败: ' + (err.response?.data?.message || err.message || err))
  } finally {
    box.exportingErrors = false
  }
}

const stopForecastBatchPoll = () => {
  if (forecastBatchPollTimer) { clearInterval(forecastBatchPollTimer); forecastBatchPollTimer = null }
}
const startForecastBatchPoll = () => {
  stopForecastBatchPoll()
  forecastBatchPollTimer = setInterval(async () => {
    try {
      const res = await querySalesForecastBatchProgress({ taskId: forecastBatch.dialog.taskId, userid: forecastCurrentUser() })
      const d = res.data || {}
      if (d.success) applyForecastBatchData(d)
      if (['done', 'cancelled', 'failed'].includes(d.status || forecastBatch.dialog.status)) {
        stopForecastBatchPoll()
        if (d.status === 'done') {
          ElMessage.success('销售预测后台计算已完成' + (d.result ? '：' + d.result : ''))
          // 后台写的是 sfaluc_t / xmdduc_t / xmdcuc005：重查左表带回展开行数，
          // 同时刷新已计算标记和右表结果，避免后台算完后左表「展开行数」一直是旧值。
          await Promise.allSettled([loadUnfinishedOrders(), loadCalculatedOrders(), loadSfaluc()])
        } else if (d.status === 'failed') {
          ElMessage.error('销售预测后台计算失败：' + (d.result || '请打开进度窗口查看原因'))
        } else if (d.status === 'cancelled') {
          ElMessage.warning('销售预测后台计算已终止')
        }
      }
    } catch (e) { /* 网络抖动不停止轮询 */ }
  }, 2000)
}
// ===== 2026-12-07 右表后台任务：查询勾选明细 / 导出EXCEL 共用提交 + 进度轮询 =====
const sfAsyncDialog = reactive({
  visible: false, action: '', taskId: '', progress: 0, status: '', stage: '', result: '', error: '',
  elapsedMs: 0, percent: 0, progressStatus: undefined, applied: false
})
let sfAsyncPollTimer = null
const stopSfAsyncPoll = () => { if (sfAsyncPollTimer) { clearInterval(sfAsyncPollTimer); sfAsyncPollTimer = null } }
const submitSalesForecastAsync = async (action, rows, columns, meta = {}) => {
  sfAsyncDialog.action = action
  sfAsyncDialog.taskId = ''
  sfAsyncDialog.progress = 0
  sfAsyncDialog.status = 'queued'
  sfAsyncDialog.stage = '任务已提交，等待后台处理'
  sfAsyncDialog.result = ''
  sfAsyncDialog.error = ''
  sfAsyncDialog.elapsedMs = 0
  sfAsyncDialog.percent = 0
  sfAsyncDialog.progressStatus = undefined
  sfAsyncDialog.applied = false
  sfAsyncDialog.visible = true
  try {
    const res = await submitSalesForecastAsyncTask({
      action, rows, columns, userid: forecastCurrentUser(),
      ent: form.enterpriseCode || '60', site: form.site || 'NBYL',
      x_flag: form.hidePhantom ? 'N' : 'Y'
    })
    const d = res.data || {}
    if (d.success === false || !d.taskId) throw new Error(d.message || '后台任务提交失败')
    sfAsyncDialog.taskId = d.taskId
    startSfAsyncPoll(meta)
  } catch (err) {
    sfAsyncDialog.status = 'failed'
    sfAsyncDialog.error = err?.message || String(err)
    sfAsyncDialog.progressStatus = 'exception'
    treeLoading.value = false
    bomExportDialog.exporting = false
    ElMessage.error('后台任务提交失败：' + sfAsyncDialog.error)
  }
}
/**
 * 2026-12-07：后台导出返回的是「左表勾选行全部展开明细」的 tree/calcList，
 * 这里按当前导出字段窗的列定义生成 aoa，格式化仍复用表格同一套函数，避免后端重复实现口径。
 */
const buildBomExportAoa = (tree, cols, dateCols) => {
  const header = [
    ...(cols || []).map(c => c.label),
    ...(dateCols || []).map(d => `${formatDateColLabel(d)}(周${weekdayOf(d)})`)
  ]
  const aoa = [header]
  const nodes = flattenTree(tree || [])
  nodes.forEach((row, idx) => {
    const line = (cols || []).map(c => {
      if (c.tpl === 'bom') {
        return [row.level === 1 ? (row.bmba001 || '') : (row.bmba003 || ''),
          row.bmba009 || '', row.bmba010 || ''].filter(Boolean).join('/')
      }
      if (c.tpl === 'rowNo') return idx + 1
      if (c.formatter) return c.formatter(row, c, row[c.key])
      if (c.date) return formatDate(row, c, row[c.key])
      const v = row[c.key]
      return v === undefined || v === null ? '' : String(v)
    })
    for (const d of (dateCols || [])) {
      line.push(isBomInDateRange(row, d) ? getBomDateValue(row, d) : 0)
    }
    aoa.push(line)
  })
  return aoa
}

const applySfAsyncResult = async (d, meta) => {
  if (sfAsyncDialog.applied) return
  sfAsyncDialog.applied = true
  const payload = d.payload || {}
  if (sfAsyncDialog.action === 'query') {
    treeLoading.value = false
    const tree = Array.isArray(payload.tree) ? payload.tree : []
    bomTree.value = addTreeIds(tree)
    bomPage.value = 1
    sfalucList.value = Array.isArray(payload.calcList) ? payload.calcList : []
    // 2026-12-07：后台 payload.merged 明确标记本次是否合并，前端据此平铺展示合并结果（不靠 shipDate 猜）
    if (payload.merged === true && sfalucList.value.length) {
      bomTree.value = buildMergedCalcNodes(sfalucList.value)
      treeMode.value = false
      bomPage.value = 1
    } else {
      applySfalucToTree()
    }
    const first = (meta.rows || [])[0]
    if (first) {
      Object.assign(currentOrder, {
        orderNo: first.xmdddocno ?? '', orderSeq: first.xmddseq ?? '', itemNo: first.xmdd001 ?? '',
        deliveryDate: first.xmdd011 ?? '', parentItem: first.parentItem ?? ''
      })
    }
    middleCollapsed.value = false
    ElMessage.success(d.result || '后台查询完成')
  } else {
    // 页面重开恢复的导出任务没有当前导出列定义，只显示完成结果，不重新下载空文件
    if (meta.skipDownload) {
      bomExportDialog.exporting = false
      ElMessage.success(d.result || '后台导出已完成')
      return
    }
    // 2026-12-07：导出左表勾选行的全部展开明细。合并模式下用合并后的平铺节点，
    // 与右表「查询勾选明细」展示口径一致；非合并模式仍用后台原始 BOM 树。
    const exportTree = payload.merged === true && Array.isArray(payload.calcList) && payload.calcList.length
      ? buildMergedCalcNodes(payload.calcList, payload.tree)
      : (Array.isArray(payload.tree) ? payload.tree : [])
    const aoa = buildBomExportAoa(exportTree, meta.cols, meta.dateCols)
    try {
      const XLSX = await import('xlsx')
      const ws = XLSX.utils.aoa_to_sheet(aoa)
      const firstRow = aoa[0] || []
      ws['!cols'] = firstRow.map(h => ({ wch: Math.max(10, Math.min(26, String(h).length * 2 + 6)) }))
      const wb = XLSX.utils.book_new()
      XLSX.utils.book_append_sheet(wb, ws, 'BOM明细')
      const dt = new Date()
      const stamp = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, '0')}-${String(dt.getDate()).padStart(2, '0')}`
      // 2026-12-07 用户要求：文件名用预测单号。单号含 '/'，必须替换 Windows 文件名非法字符；
      // 单号太多时只保留首个+数量，避免文件名过长。
      const safeDocNos = (meta.docNos || [])
        .map(v => String(v).trim().replace(/[\\/:*?"<>|]/g, '_'))
        .filter(Boolean)
      let docPart = ''
      if (safeDocNos.length === 1) docPart = safeDocNos[0]
      else if (safeDocNos.length > 1 && safeDocNos.length <= 3) docPart = safeDocNos.join('_')
      else if (safeDocNos.length > 3) docPart = `${safeDocNos[0]}等${safeDocNos.length}单`
      const fileName = docPart ? `销售预测BOM明细_${docPart}_${stamp}.xlsx` : `销售预测BOM明细_${stamp}.xlsx`
      XLSX.writeFile(wb, fileName)
      saveBomExportSelected()
      bomExportDialog.visible = false
      ElMessage.success(d.result || '后台导出完成')
    } catch (e) {
      ElMessage.error('后台数据已整理，但生成 Excel 失败：' + (e?.message || e))
    } finally {
      bomExportDialog.exporting = false
    }
  }
}
/**
 * 2026-12-07：查看后台进度时，查询结果不再自动回填右表，先弹确认框询问「是否显示查询结果」。
 * 口径：只有 query 任务询问；export 任务沿用原逻辑（完成即按当时列定义下载，或页面重开只展示摘要）。
 * 坑点：选「否」只跳过 applySfAsyncResult，applied 保持 false，再次点「查询进度」仍可重新询问并显示。
 */
const confirmShowSfAsyncResult = async (d, meta) => {
  if (sfAsyncDialog.action !== 'query') {
    await applySfAsyncResult(d, meta)
    return
  }
  try {
    await ElMessageBox.confirm(
      '后台查询已完成，是否把查询结果显示到前端右表？',
      '显示查询结果',
      { confirmButtonText: '是', cancelButtonText: '否', type: 'info', closeOnClickModal: false }
    )
    await applySfAsyncResult(d, meta)
  } catch (e) {
    // 选「否」或关闭询问框：不回填右表，进度弹窗保留完成状态与结果摘要
    sfAsyncDialog.result = (d.result || '后台查询已完成') + '（未显示结果）'
  }
}
/**
 * 2026-12-07 页面重开后查看后台任务：台账在内存里，按账号+动作取最近任务。
 * 已完成查询先询问是否显示、用户确认后才回填右表；已完成的导出只展示结果（导出列定义只存在当时的页面里，不重复下载）。
 */
const openLatestSfAsyncTask = async (action) => {
  try {
    const res = await queryLatestSalesForecastAsyncTask({ userid: forecastCurrentUser(), action })
    const d = res.data || {}
    if (d.success === false || !d.taskId) {
      ElMessage.info(action === 'query' ? '没有可查看的后台查询任务' : '没有可查看的后台导出任务')
      return
    }
    Object.assign(sfAsyncDialog, {
      visible: true, action, taskId: d.taskId, status: d.status || '', stage: d.stage || '',
      result: d.result || '', error: d.error || '', progress: Number(d.progress || 0),
      elapsedMs: 0, percent: Number(d.progress || 0), applied: false,
      progressStatus: d.status === 'failed' ? 'exception' : d.status === 'done' ? 'success' : undefined
    })
    if (['done', 'failed', 'cancelled'].includes(sfAsyncDialog.status)) {
      // 2026-12-07：查看进度时不再自动回填，先询问是否显示查询结果
      if (sfAsyncDialog.status === 'done' && action === 'query') await confirmShowSfAsyncResult(d, {})
    } else {
      // 进行中的查询任务：轮询完成后同样先询问；导出任务沿用 skipDownload 只展示摘要
      startSfAsyncPoll(action === 'export' ? { skipDownload: true } : { askShowResult: true })
    }
  } catch (err) {
    ElMessage.error('恢复后台任务失败：' + (err?.message || err))
  }
}

const startSfAsyncPoll = (meta = {}) => {
  stopSfAsyncPoll()
  sfAsyncPollTimer = setInterval(async () => {
    try {
      const res = await querySalesForecastAsyncTaskProgress({
        taskId: sfAsyncDialog.taskId, userid: forecastCurrentUser(), action: sfAsyncDialog.action
      })
      const d = res.data || {}
      if (d.success === false) return
      sfAsyncDialog.status = d.status || ''
      sfAsyncDialog.stage = d.stage || ''
      sfAsyncDialog.result = d.result || ''
      sfAsyncDialog.error = d.error || ''
      sfAsyncDialog.progress = Number(d.progress || 0)
      sfAsyncDialog.elapsedMs = Number(d.elapsedMs || 0)
      sfAsyncDialog.percent = sfAsyncDialog.progress
      sfAsyncDialog.progressStatus = sfAsyncDialog.status === 'failed' ? 'exception'
        : sfAsyncDialog.status === 'done' ? 'success' : undefined
      if (['done', 'failed', 'cancelled'].includes(sfAsyncDialog.status)) {
        stopSfAsyncPoll()
        // 2026-12-07：仅「查看进度」恢复的查询任务（askShowResult）完成后询问是否显示；
        // 用户刚提交查询时仍自动回填，保持原有即时体验
        if (sfAsyncDialog.status === 'done') {
          if (meta.askShowResult && sfAsyncDialog.action === 'query') await confirmShowSfAsyncResult(d, meta)
          else await applySfAsyncResult(d, meta)
        }
        else {
          treeLoading.value = false
          bomExportDialog.exporting = false
          ElMessage.error(sfAsyncDialog.error || '后台任务失败')
        }
      }
    } catch (e) { /* 网络抖动不停止轮询 */ }
  }, 1500)
}

const onSubmitForecastBatch = async () => {
  // 只提交左表勾选行：预测三键 + 交期 + 主件品号，后端逐行复用 calculateSfaluc，不碰未勾选项
  const orders = unfinishedList.value
    .filter(r => forecastCheckedIds.value.has(forecastRowKey(r)))
    .map(r => ({
      xmdddocno: r.xmdddocno ?? '',
      // 项次传数字，与后端 NUMBER 列同型，避免字符串隐式转换
      xmddseq: Number(r.xmddseq),
      xmdd001: r.xmdd001 ?? '',
      xmdcucdocno: r.xmdcucdocno ?? r.xmdddocno ?? '',
      deliveryDate: r.xmdd011 ?? '',
      parentItem: r.parentItem ?? ''
    }))
  if (!orders.length) {
    ElMessage.warning('请先在左侧预测明细表勾选要计算的行')
    return
  }
  // 2026-12-07 确认框内直接给「相同出货日期合并相同品号」勾选项：默认沿用工具条当前值（页面初始已勾上），
  // 用户在弹窗里改勾选即按本次勾选提交，并同步回工具条避免界面与任务口径不一致。
  // 坑：ElMessageBox 对静态 VNode 不会重渲染，直接传 h('div',...) 里的 ElCheckbox 点击后不回显（看着"勾不上"）。
  // 必须用带自身响应式状态的组件渲染 message，ref 变化触发组件重渲染，勾选才可逆。
  const confirmMerge = ref(form.mergeSameItemByShipDate)
  const ConfirmBody = defineComponent({
    setup() {
      return () => h('div', { style: 'line-height: 1.9; text-align: left;' }, [
        h('div', null, `将把勾选的 ${orders.length} 行预测数据提交到后台逐行计算（复用「计算」的同一口径，写入 sfaluc_t / xmdduc_t）。提交后无需停留在本页面，可随时打开「后台进度」查看或终止。`),
        h('div', { style: 'margin-top: 10px; display: flex; align-items: center; gap: 6px;' }, [
          h('span', null, '相同出货日期合并相同品号：'),
          h(ElCheckbox, {
            modelValue: confirmMerge.value,
            'onUpdate:modelValue': v => { confirmMerge.value = v },
            size: 'small'
          })
        ])
      ])
    }
  })
  try {
    await ElMessageBox.confirm(
      h(ConfirmBody),
      '销售预测后台计算提交',
      { confirmButtonText: '提交', cancelButtonText: '取消', type: 'warning' }
    )
  } catch (e) { return }
  form.mergeSameItemByShipDate = confirmMerge.value
  forecastBatch.submitting = true
  try {
    const res = await submitSalesForecastBatch({
      userid: forecastCurrentUser(),
      userName: forecastCurrentName(),
      ent: form.enterpriseCode || '60',
      site: form.site || 'NBYL',
      x_flag: form.hidePhantom ? 'N' : 'Y',
      // 2026-12-07：后台逐行计算也按同出货日+同品号合并（取确认框内本次勾选值）
      mergeSameItemByShipDate: form.mergeSameItemByShipDate,
      orders
    })
    if (res.data?.success !== true) {
      ElMessage.error(res.data?.message || '后台提交失败')
      return
    }
    applyForecastBatchData({ taskId: res.data.taskId, progress: 0, status: 'queued', stage: '任务已提交，等待执行', result: '', cancelable: false })
    forecastBatch.dialog.visible = true
    startForecastBatchPoll()
    ElMessage.success('后台任务已提交，任务号 ' + res.data.taskId)
  } catch (e) {
    ElMessage.error('后台提交失败：' + (e.response?.data?.message || e.message))
  } finally {
    forecastBatch.submitting = false
  }
}
const onCancelForecastBatch = async () => {
  if (!forecastBatch.dialog.taskId) return
  try {
    await ElMessageBox.confirm('确认终止该后台任务？已完成的行不会回滚，剩余行将不再计算。', '终止后台任务', { type: 'warning' })
  } catch (e) { return }
  forecastBatch.cancelling = true
  try {
    const res = await cancelSalesForecastBatch({ taskId: forecastBatch.dialog.taskId })
    if (res.data?.success) {
      ElMessage.success(res.data.message || '已发送终止指令')
      const p = await querySalesForecastBatchProgress({ taskId: forecastBatch.dialog.taskId, userid: forecastCurrentUser() })
      if (p.data?.success) applyForecastBatchData(p.data)
    } else {
      ElMessage.warning(res.data?.message || '终止失败')
    }
  } catch (e) {
    ElMessage.warning('终止请求失败：' + (e.response?.data?.message || e.message))
  } finally {
    forecastBatch.cancelling = false
  }
}
/** 页面重开时按账号恢复正在运行的后台任务，继续轮询 */
const resumeLatestForecastBatchTask = async () => {
  try {
    const res = await queryLatestSalesForecastBatch({ userid: forecastCurrentUser(), ent: form.enterpriseCode || '60' })
    const d = res.data || {}
    if (!d.success || !d.taskId) return
    applyForecastBatchData(d)
    if (d.status === 'running' || d.status === 'queued') {
      forecastBatch.dialog.visible = true
      startForecastBatchPoll()
    }
  } catch (e) { /* 恢复失败不影响页面正常使用 */ }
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

/* 左右双表并排：左订单 + 右 BOM 树 */
.tables-wrap {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
}

/* 2026-12-06 右表工具条：与左表 .unfinished-toolbar 同款紧凑单行，表格高度按实测扣减 */
.tables-wrap .left-panel .bom-toolbar {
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
.tables-wrap .left-panel .bom-toolbar .el-button { font-size: 12px; }

.tables-wrap .left-panel {
  flex: 1 1 0%;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

/* 最左侧预测订单明细表面板 */
.tables-wrap .unfinished-panel {
  flex: 0 0 auto;
  min-width: 0;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}
/* 2026-12-06：标题风格对齐主计划——两行紧凑工具条（56px），高度在 measureTableHeight 中按 ref 实测扣减 */
.tables-wrap .unfinished-panel .unfinished-toolbar {
  flex: 0 0 56px;
  height: 56px;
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
/* 工具条里的按钮/控件一律小而紧凑，与主计划左表一致 */
.tables-wrap .unfinished-panel .unfinished-toolbar .el-button,
.tables-wrap .unfinished-panel .unfinished-toolbar .el-input {
  font-size: 12px;
}

/* 左表与 BOM 明细表的底部横向滚动条常显（Element Plus 默认只在 hover/滚动时淡入） */
.tables-wrap :deep(.el-table .el-scrollbar__bar.is-horizontal) {
  opacity: 1 !important;
  bottom: 0;
}
.tables-wrap :deep(.el-table .el-scrollbar__thumb) {
  background-color: #c0c4cc;
}

/* 2026-12-06 左右表底部分页条：固定 40px 高、右对齐；表格高度在 measureTableHeight 中按实测扣减 */
.tables-wrap .forecast-pagination {
  flex: 0 0 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding-right: 6px;
  background: #fff;
  border-top: 1px solid #ebeef5;
}

/* 常驻原生横向滚动条：固定在表底部，与表格内部滚动双向同步 */
.dr-hscroll {
  flex: 0 0 14px;
  height: 14px;
  overflow-x: scroll;
  overflow-y: hidden;
  background: #f5f7fa;
  border-top: 1px solid #dcdfe6;
  box-sizing: border-box;
}
.dr-hscroll-inner {
  height: 1px;
}
.dr-hscroll::-webkit-scrollbar {
  height: 12px;
}
.dr-hscroll::-webkit-scrollbar-track {
  background: #f5f7fa;
}
.dr-hscroll::-webkit-scrollbar-thumb {
  background: #c0c4cc;
  border-radius: 6px;
}
.dr-hscroll::-webkit-scrollbar-thumb:hover {
  background: #909399;
}

/* 约束表格不溢出所在面板，避免遮挡中间的拖拽把手 */
.tables-wrap .left-panel > :deep(.el-table) {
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

/* 折叠态侧栏窄条：26px 竖条，竖排文字 + 箭头，点击展开 */
.tables-wrap .collapsed-strip {
  flex: 0 0 26px;
  width: 26px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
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
  letter-spacing: 2px;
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

/* 明细表（未出货/BOM）表头背景蓝色 */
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

/* 最左侧未出货订单表：wpsl <= 0 的行 → 浅蓝背景 */
.tables-wrap .unfinished-panel :deep(.el-table .wpsl-zero-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 已计算过的订单行：浅蓝底（与 wpsl<=0 同色） */
.tables-wrap .unfinished-panel :deep(.el-table .calculated-row > td.el-table__cell) {
  background-color: #cfe3ff !important;
}

/* 2026-12-07 两段式导入：导入时不标黄；保存后仍不能保存的行黄底（原因在备注列，只提示不落库） */
.tables-wrap .unfinished-panel :deep(.el-table .forecast-import-error-row > td.el-table__cell) {
  background-color: #fff2b2 !important;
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

/* BOM 明细表（右表）所有行背景保持透明：覆盖上方 current-row 灰底 */
.tables-wrap .left-panel :deep(.el-table__body tr.current-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table .current-row),
.tables-wrap .left-panel :deep(.el-table .current-row td),
.tables-wrap .left-panel :deep(.el-table__body tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__body tr:hover > td.el-table__cell) {
  background-color: transparent !important;
}
/* fixed 列有独立的表格 DOM，单独覆盖；同时清掉 CSS 变量与 .cell 上的 hover 底色 */
.tables-wrap .left-panel :deep(.el-table) {
  --el-table-row-hover-bg-color: transparent;
}
.tables-wrap .left-panel :deep(.el-table__fixed tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__fixed tr:hover > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__fixed-right tr.hover-row > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__fixed-right tr:hover > td.el-table__cell),
.tables-wrap .left-panel :deep(.el-table__body tr.hover-row > td.el-table__cell .cell),
.tables-wrap .left-panel :deep(.el-table__body tr:hover > td.el-table__cell .cell),
.tables-wrap .left-panel :deep(.el-table__fixed tr.hover-row > td.el-table__cell .cell),
.tables-wrap .left-panel :deep(.el-table__fixed tr:hover > td.el-table__cell .cell) {
  background-color: transparent !important;
}

/* BOM 行表头：按钮靠左 */
.tree-card :deep(.el-table th.el-table__cell > .cell > .el-button) {
  vertical-align: middle;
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

/* 动态表头：排序图标 + 右键列设置入口（与物料计划排程一致） */
.schedule-page :deep(.el-table th.el-table__cell .cell) {
  display: flex;
  align-items: center;
  justify-content: center;
}
.schedule-page :deep(.col-th) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  line-height: 1;
  max-width: 100%;
}
.schedule-page :deep(.col-th-label) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.schedule-page :deep(.col-sort) {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  cursor: pointer;
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
  line-height: 1;
  user-select: none;
}
.schedule-page :deep(.col-sort:hover),
.schedule-page :deep(.col-sort.is-active),
.schedule-page :deep(.col-sort.is-asc),
.schedule-page :deep(.col-sort.is-desc) {
  color: #fff;
  font-weight: 700;
}

.card-title {
  font-weight: 600;
  font-size: 16px;
}

.basic-form {
  padding-right: 16px;
}

/* 计算进度遮罩 */
.calc-progress-mask {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.35);
}
.calc-progress-card {
  width: 360px;
  padding: 22px 24px 18px;
  background: #fff;
  border-radius: 6px;
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.2);
}
.calc-progress-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 16px;
}
.calc-progress-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 12px;
  text-align: center;
}

.form-btn-row {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
}

/* 操作按钮成组并居中 */
.form-btn-row .op-btns {
  grid-column: 2;
  display: inline-flex;
  align-items: center;
  justify-self: center;
}

/* 查询结果条数 */
.form-btn-row .result-count {
  margin-left: 8px;
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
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

/* 销售预测筛选栏日期区间：外层强制 200px；内部输入框保持默认 39% 比例，不要再设固定宽度，
   否则两个内部输入框各 200px 会撑破外层导致文字/框错位 */
.forecast-date-range,
.forecast-date-range.el-date-editor {
  width: 200px !important;
  min-width: 200px !important;
  flex: 0 0 200px !important;
}
/* 清除按钮 X 收进「止」文本框内，不要浮在框外远处 */
.forecast-date-range .el-range__close-icon {
  margin-left: -14px !important;
}

/* 2026-12-06 左表表头风格（与主计划表一致）：拖拽/排序/筛选三角 + 右键列设置菜单。
   弹出层被 teleport 到 body，故放在全局 style，与 MainSchedule.vue 同款类名/口径。 */
.hdr-inner { position: relative; display: flex; align-items: center; width: 100%; height: 100%; cursor: move; user-select: none; }
.hdr-label { flex: 1 1 auto; min-width: 0; padding-right: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.hdr-auto { position: absolute; right: 0; bottom: 0; display: inline-flex; align-items: center; justify-content: center; width: 12px; height: 12px; cursor: pointer; color: #909399; font-size: 10px; line-height: 1; }
.hdr-auto:hover { color: #409eff; }
.hdr-auto.is-active { color: #409eff; font-size: 0; }
.hdr-auto.is-active::before { content: '⧖'; font-size: 14px; line-height: 1; }
/* 表头蓝底：三角与时纺锤都用白色，与主计划表一致 */
.hdr-auto-plan, .hdr-auto-plan:hover, .hdr-auto-plan.is-active { color: #fff; text-shadow: 0 0 1px rgba(0,0,0,.35); }
.hdr-auto-body { display: flex; flex-direction: column; gap: 6px; }
.hdr-auto-actions { display: flex; align-items: center; justify-content: space-between; }
.hdr-auto-sep { height: 1px; background: #ebeef5; margin: 2px 0; }
.hdr-auto-sub { font-size: 12px; color: #606266; }
.hdr-auto-checks { display: flex; flex-direction: column; gap: 2px; max-height: 220px; overflow-y: auto; padding: 4px 2px; }
.hdr-auto-checks .el-checkbox { height: 22px; margin-right: 0; }
.hdr-auto-foot { display: flex; justify-content: flex-end; border-top: 1px solid #ebeef5; padding-top: 6px; }
.hdr-colmenu { position: fixed; z-index: 4000; width: 320px; background: #fff; border: 1px solid #dcdfe6; border-radius: 4px; box-shadow: 0 2px 12px rgba(0,0,0,.15); }
.hdr-colmenu-head, .hdr-colmenu-foot { display: flex; align-items: center; justify-content: space-between; padding: 8px 10px; border-bottom: 1px solid #ebeef5; font-size: 12px; font-weight: 600; }
.hdr-colmenu-foot { border-bottom: none; border-top: 1px solid #ebeef5; justify-content: flex-end; gap: 8px; }
.hdr-colmenu-ops { display: flex; gap: 6px; }
.hdr-colmenu-body { max-height: 360px; overflow-y: auto; padding: 6px 10px; }
.hdr-colmenu-item { display: flex; align-items: center; justify-content: space-between; gap: 6px; min-height: 24px; font-size: 12px; }
.hdr-colmenu-fixed { display: flex; align-items: center; gap: 4px; }
/* 导出字段选择弹窗：字段按多列网格排布，便于快速勾选 */
.export-field-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; font-size: 12px; color: #606266; }
.export-field-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 4px 8px; max-height: 380px; overflow-y: auto; }
.export-field-grid .el-checkbox { height: 24px; margin-right: 0; }
</style>
