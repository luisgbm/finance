package com.luisgbm.finance.data.repository

import com.luisgbm.finance.data.local.CategoryDao
import com.luisgbm.finance.data.local.CategoryEntity
import com.luisgbm.finance.domain.model.Category
import com.luisgbm.finance.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class CategoryRepository @Inject constructor(private val dao: CategoryDao) {
    val categories: Flow<List<Category>> = dao.observeAll()

    suspend fun create(name: String, type: CategoryType): Long = dao.insert(CategoryEntity(name = name, type = type))

    suspend fun update(category: Category) {
        val updated = dao.update(CategoryEntity(category.id, category.type, category.name))
        check(updated == 1) { "Category ${category.id} not found" }
    }

    /** Also deletes every transaction and schedule in the category. */
    suspend fun delete(id: Long) = dao.delete(id)
}
