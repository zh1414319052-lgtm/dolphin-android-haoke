// SPDX-License-Identifier: GPL-2.0-or-later

// Haoke build: lets the Android app supply the translation table used by Common::GetStringT, so
// strings produced by the native core follow the same language as the Android UI.

#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>

#include <jni.h>

#include "Common/MsgHandler.h"
#include "jni/Localization.h"
#include "jni/AndroidCommon/AndroidCommon.h"

namespace
{
using TranslationTable = std::unordered_map<std::string, std::string>;

std::mutex s_table_mutex;
std::shared_ptr<const TranslationTable> s_table;
std::once_flag s_register_once;
std::atomic<bool> s_prefer_simplified_chinese_titles{false};

std::string TranslateString(const char* text)
{
  std::shared_ptr<const TranslationTable> table;
  {
    std::lock_guard lock(s_table_mutex);
    table = s_table;
  }
  if (table)
  {
    const auto it = table->find(text);
    if (it != table->end())
      return it->second;
  }
  return text;
}
}  // namespace

bool Haoke::PreferSimplifiedChineseTitles()
{
  return s_prefer_simplified_chinese_titles.load(std::memory_order_relaxed);
}

extern "C" {

JNIEXPORT void JNICALL Java_org_dolphinemu_dolphinemu_NativeLibrary_SetChineseGameTitles(
    JNIEnv*, jclass, jboolean enabled)
{
  s_prefer_simplified_chinese_titles.store(enabled == JNI_TRUE, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL Java_org_dolphinemu_dolphinemu_NativeLibrary_SetTranslations(
    JNIEnv* env, jclass, jobjectArray sources, jobjectArray translations)
{
  std::shared_ptr<TranslationTable> table;
  const jsize count = env->GetArrayLength(sources);
  if (count > 0 && count == env->GetArrayLength(translations))
  {
    table = std::make_shared<TranslationTable>();
    table->reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i)
    {
      auto source = static_cast<jstring>(env->GetObjectArrayElement(sources, i));
      auto translation = static_cast<jstring>(env->GetObjectArrayElement(translations, i));
      if (source && translation)
        table->insert_or_assign(GetJString(env, source), GetJString(env, translation));
      env->DeleteLocalRef(source);
      env->DeleteLocalRef(translation);
    }
  }

  {
    std::lock_guard lock(s_table_mutex);
    s_table = std::move(table);
  }
  std::call_once(s_register_once, [] { Common::RegisterStringTranslator(TranslateString); });
}

}  // extern "C"
