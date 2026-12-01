#pragma once
#ifdef __ANDROID__
#include "glad/gles2.h"
#include <unordered_map>
#include <cstddef>
#include <cstdint>
#ifndef GL_DYNAMIC_STORAGE_BIT
#define GL_DYNAMIC_STORAGE_BIT 0
#endif
#ifndef GL_TEXTURE_LOD_BIAS
#define GL_TEXTURE_LOD_BIAS 0x8501
#endif

namespace AndroidGLCompat {
inline std::unordered_map<GLuint, GLenum>& textureTargets() { static std::unordered_map<GLuint, GLenum> v; return v; }
inline std::unordered_map<GLuint, GLuint>& vaoBuffers() { static std::unordered_map<GLuint, GLuint> v; return v; }
inline std::unordered_map<GLuint, GLsizei>& vaoStrides() { static std::unordered_map<GLuint, GLsizei> v; return v; }
struct Attribute { GLint size; GLenum type; GLboolean normalized; GLuint offset; };
inline std::unordered_map<GLuint, std::unordered_map<GLuint, Attribute>>& vaoAttributes() { static std::unordered_map<GLuint, std::unordered_map<GLuint, Attribute>> v; return v; }
inline std::unordered_map<GLuint, GLintptr>& vaoOffsets() { static std::unordered_map<GLuint, GLintptr> v; return v; }
inline GLenum textureTarget(GLuint id) { auto& m=textureTargets(); auto i=m.find(id); return i==m.end()?GL_TEXTURE_2D:i->second; }
}

inline void glProgramUniform1i(GLuint program, GLint location, GLint v) { glUseProgram(program); glUniform1i(location,v); }
inline void glProgramUniform1f(GLuint program, GLint location, GLfloat v) { glUseProgram(program); glUniform1f(location,v); }
inline void glProgramUniform2fv(GLuint program, GLint location, GLsizei count, const GLfloat* v) { glUseProgram(program); glUniform2fv(location,count,v); }
inline void glProgramUniform3fv(GLuint program, GLint location, GLsizei count, const GLfloat* v) { glUseProgram(program); glUniform3fv(location,count,v); }
inline void glProgramUniform4fv(GLuint program, GLint location, GLsizei count, const GLfloat* v) { glUseProgram(program); glUniform4fv(location,count,v); }
inline void glProgramUniformMatrix3fv(GLuint program, GLint location, GLsizei count, GLboolean transpose, const GLfloat* v) { glUseProgram(program); glUniformMatrix3fv(location,count,transpose,v); }
inline void glProgramUniformMatrix4fv(GLuint program, GLint location, GLsizei count, GLboolean transpose, const GLfloat* v) { glUseProgram(program); glUniformMatrix4fv(location,count,transpose,v); }
inline void glCreateVertexArrays(GLsizei n, GLuint* arrays) { glGenVertexArrays(n, arrays); }
inline void glCreateBuffers(GLsizei n, GLuint* buffers) { glGenBuffers(n, buffers); }
inline void glNamedBufferData(GLuint buffer, GLsizeiptr size, const void* data, GLenum usage) { glBindBuffer(GL_ARRAY_BUFFER, buffer); glBufferData(GL_ARRAY_BUFFER, size, data, usage); }
inline void glNamedBufferStorage(GLuint buffer, GLsizeiptr size, const void* data, GLbitfield) { glBindBuffer(GL_UNIFORM_BUFFER, buffer); glBufferData(GL_UNIFORM_BUFFER, size, data, GL_DYNAMIC_DRAW); }
inline void glNamedBufferSubData(GLuint buffer, GLintptr offset, GLsizeiptr size, const void* data) { glBindBuffer(GL_UNIFORM_BUFFER, buffer); glBufferSubData(GL_UNIFORM_BUFFER, offset, size, data); }
inline void glVertexArrayElementBuffer(GLuint vao, GLuint buffer) { glBindVertexArray(vao); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffer); }
inline void glVertexArrayVertexBuffer(GLuint vao, GLuint, GLuint buffer, GLintptr offset, GLsizei stride) { glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, buffer); AndroidGLCompat::vaoBuffers()[vao]=buffer; AndroidGLCompat::vaoStrides()[vao]=stride; AndroidGLCompat::vaoOffsets()[vao]=offset; }
inline void glEnableVertexArrayAttrib(GLuint vao, GLuint index) { glBindVertexArray(vao); glEnableVertexAttribArray(index); }
inline void glVertexArrayAttribFormat(GLuint vao, GLuint index, GLint size, GLenum type, GLboolean normalized, GLuint relativeoffset) { glBindVertexArray(vao); GLsizei stride=AndroidGLCompat::vaoStrides()[vao]; AndroidGLCompat::vaoAttributes()[vao][index]={size,type,normalized,relativeoffset}; glVertexAttribPointer(index,size,type,normalized,stride,reinterpret_cast<const void*>(static_cast<uintptr_t>(relativeoffset))); }
inline void glVertexArrayAttribBinding(GLuint, GLuint, GLuint) {}
inline void glCreateTextures(GLenum target, GLsizei n, GLuint* textures) { glGenTextures(n,textures); for(GLsizei i=0;i<n;++i) AndroidGLCompat::textureTargets()[textures[i]]=target; }
inline void glTextureStorage2D(GLuint texture, GLsizei levels, GLenum internalformat, GLsizei width, GLsizei height) { GLenum target=AndroidGLCompat::textureTarget(texture); glBindTexture(target,texture); glTexStorage2D(target,levels,internalformat,width,height); }
inline void glTextureSubImage2D(GLuint texture, GLint level, GLint x, GLint y, GLsizei width, GLsizei height, GLenum format, GLenum type, const void* pixels) { GLenum target=AndroidGLCompat::textureTarget(texture); glBindTexture(target,texture); glTexSubImage2D(target,level,x,y,width,height,format,type,pixels); }
inline void glTextureSubImage3D(GLuint texture, GLint level, GLint x, GLint y, GLint z, GLsizei width, GLsizei height, GLsizei depth, GLenum format, GLenum type, const void* pixels) { GLenum target=AndroidGLCompat::textureTarget(texture); glBindTexture(target,texture); if(target==GL_TEXTURE_CUBE_MAP && depth==1) glTexSubImage2D(GL_TEXTURE_CUBE_MAP_POSITIVE_X+z,level,x,y,width,height,format,type,pixels); else glTexSubImage3D(target,level,x,y,z,width,height,depth,format,type,pixels); }
inline void glTextureParameteri(GLuint texture, GLenum pname, GLint param) { GLenum target=AndroidGLCompat::textureTarget(texture); glBindTexture(target,texture); glTexParameteri(target,pname,param); }
inline void glTextureParameterf(GLuint texture, GLenum pname, GLfloat param) { if(pname==GL_TEXTURE_LOD_BIAS) return; GLenum target=AndroidGLCompat::textureTarget(texture); glBindTexture(target,texture); glTexParameterf(target,pname,param); }
inline void glGenerateTextureMipmap(GLuint texture) { GLenum target=AndroidGLCompat::textureTarget(texture); glBindTexture(target,texture); glGenerateMipmap(target); }
inline void glBindTextureUnit(GLuint unit, GLuint texture) { GLenum target=AndroidGLCompat::textureTarget(texture); glActiveTexture(GL_TEXTURE0+unit); glBindTexture(target,texture); }
inline void glPolygonMode(GLenum, GLenum) {}
inline void glDrawElementsBaseVertex(GLenum mode, GLsizei count, GLenum type, const void* indices, GLint basevertex) {
    {
        GLint current_vao = 0;
        glGetIntegerv(GL_VERTEX_ARRAY_BINDING, &current_vao);
        GLuint vao = static_cast<GLuint>(current_vao);
        auto attrs = AndroidGLCompat::vaoAttributes().find(vao);
        auto stride_it = AndroidGLCompat::vaoStrides().find(vao);
        if (attrs != AndroidGLCompat::vaoAttributes().end() && stride_it != AndroidGLCompat::vaoStrides().end()) {
            glBindBuffer(GL_ARRAY_BUFFER, AndroidGLCompat::vaoBuffers()[vao]);
            GLsizei stride = stride_it->second;
            GLintptr base = AndroidGLCompat::vaoOffsets()[vao] + static_cast<GLintptr>(basevertex) * stride;
            for (const auto& entry : attrs->second) {
                const auto& a = entry.second;
                glVertexAttribPointer(entry.first,a.size,a.type,a.normalized,stride,reinterpret_cast<const void*>(static_cast<uintptr_t>(base+a.offset)));
            }
        }
    }
    glDrawElements(mode,count,type,indices);
}
#endif
