; ModuleID = 'TVMMod'
source_filename = "TVMMod"
target datalayout = "e-m:e-p270:32:32-p271:32:32-p272:64:64-i64:64-f80:128-n8:16:32:64-S128"
target triple = "x86_64-pc-linux-gnu"

%0 = type { double }
%1 = type { i8*, %2, i32, %3, i64*, i64*, i64 }
%2 = type { i32, i32 }
%3 = type { i8, i8, i16 }

@__tvm_module_ctx = linkonce dllexport local_unnamed_addr global i8* null, align 8
@__TVMFuncCall = linkonce dllexport local_unnamed_addr global i32 (i8*, %0*, i32*, i32, %0*, i32*)* null, align 8
@__TVMBackendGetFuncFromEnv = linkonce dllexport local_unnamed_addr global i32 (i8*, i8*, i8**)* null, align 8
@__TVMAPISetLastError = linkonce dllexport local_unnamed_addr global void (i8*)* null, align 8
@.str = private constant [55 x i8] c"Assert fail: num_args == 3, main: num_args should be 3\00", align 1
@.str.1 = private constant [134 x i8] c"Assert fail: A_handle_code == 3 or A_handle_code == 13 or A_handle_code == 7 or A_handle_code == 4, main: Expect arg[0] to be pointer\00", align 1
@.str.2 = private constant [134 x i8] c"Assert fail: B_handle_code == 3 or B_handle_code == 13 or B_handle_code == 7 or B_handle_code == 4, main: Expect arg[1] to be pointer\00", align 1
@.str.3 = private constant [134 x i8] c"Assert fail: C_handle_code == 3 or C_handle_code == 13 or C_handle_code == 7 or C_handle_code == 4, main: Expect arg[2] to be pointer\00", align 1
@.str.4 = private constant [103 x i8] c"Assert fail: 4 == T.tvm_struct_get(A_handle, 0, 4, \22int32\22), main.A_handle.ndim is expected to equal 4\00", align 1
@.str.5 = private constant [237 x i8] c"Assert fail: T.tvm_struct_get(A_handle, 0, 5, \22uint8\22) == T.uint8(0) and T.tvm_struct_get(A_handle, 0, 6, \22uint8\22) == T.uint8(32) and T.tvm_struct_get(A_handle, 0, 7, \22uint16\22) == T.uint16(1), main.A_handle.dtype is expected to be int32\00", align 1
@.str.6 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_A_handle_shape[0]) == 1, Argument main.A_handle.shape[0] has an unsatisfied constraint: 1 == T.Cast(\22int32\22, main_A_handle_shape[0])\00", align 1
@.str.7 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_A_handle_shape[1]) == 1, Argument main.A_handle.shape[1] has an unsatisfied constraint: 1 == T.Cast(\22int32\22, main_A_handle_shape[1])\00", align 1
@.str.8 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_A_handle_shape[2]) == 8, Argument main.A_handle.shape[2] has an unsatisfied constraint: 8 == T.Cast(\22int32\22, main_A_handle_shape[2])\00", align 1
@.str.9 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_A_handle_shape[3]) == 8, Argument main.A_handle.shape[3] has an unsatisfied constraint: 8 == T.Cast(\22int32\22, main_A_handle_shape[3])\00", align 1
@.str.10 = private constant [164 x i8] c"Assert fail: 1 == T.Cast(\22int32\22, main_A_handle_strides[3]) and 8 == T.Cast(\22int32\22, main_A_handle_strides[2]), main.A_handle.strides: expected to be compact array\00", align 1
@.str.11 = private constant [196 x i8] c"Assert fail: T.uint64(0) == T.tvm_struct_get(A_handle, 0, 8, \22uint64\22), Argument main.A_handle.byte_offset has an unsatisfied constraint: T.uint64(0) == T.tvm_struct_get(A_handle, 0, 8, \22uint64\22)\00", align 1
@.str.12 = private constant [178 x i8] c"Assert fail: T.tvm_struct_get(A_handle, 0, 10, \22int32\22) == 12, Argument main.A_handle.device_type has an unsatisfied constraint: 12 == T.tvm_struct_get(A_handle, 0, 10, \22int32\22)\00", align 1
@.str.13 = private constant [103 x i8] c"Assert fail: 4 == T.tvm_struct_get(B_handle, 0, 4, \22int32\22), main.B_handle.ndim is expected to equal 4\00", align 1
@.str.14 = private constant [237 x i8] c"Assert fail: T.tvm_struct_get(B_handle, 0, 5, \22uint8\22) == T.uint8(0) and T.tvm_struct_get(B_handle, 0, 6, \22uint8\22) == T.uint8(32) and T.tvm_struct_get(B_handle, 0, 7, \22uint16\22) == T.uint16(1), main.B_handle.dtype is expected to be int32\00", align 1
@.str.15 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_B_handle_shape[0]) == 1, Argument main.B_handle.shape[0] has an unsatisfied constraint: 1 == T.Cast(\22int32\22, main_B_handle_shape[0])\00", align 1
@.str.16 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_B_handle_shape[1]) == 1, Argument main.B_handle.shape[1] has an unsatisfied constraint: 1 == T.Cast(\22int32\22, main_B_handle_shape[1])\00", align 1
@.str.17 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_B_handle_shape[2]) == 8, Argument main.B_handle.shape[2] has an unsatisfied constraint: 8 == T.Cast(\22int32\22, main_B_handle_shape[2])\00", align 1
@.str.18 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_B_handle_shape[3]) == 8, Argument main.B_handle.shape[3] has an unsatisfied constraint: 8 == T.Cast(\22int32\22, main_B_handle_shape[3])\00", align 1
@.str.19 = private constant [164 x i8] c"Assert fail: 1 == T.Cast(\22int32\22, main_B_handle_strides[3]) and 8 == T.Cast(\22int32\22, main_B_handle_strides[2]), main.B_handle.strides: expected to be compact array\00", align 1
@.str.20 = private constant [196 x i8] c"Assert fail: T.uint64(0) == T.tvm_struct_get(B_handle, 0, 8, \22uint64\22), Argument main.B_handle.byte_offset has an unsatisfied constraint: T.uint64(0) == T.tvm_struct_get(B_handle, 0, 8, \22uint64\22)\00", align 1
@.str.21 = private constant [178 x i8] c"Assert fail: T.tvm_struct_get(B_handle, 0, 10, \22int32\22) == 12, Argument main.B_handle.device_type has an unsatisfied constraint: 12 == T.tvm_struct_get(B_handle, 0, 10, \22int32\22)\00", align 1
@.str.22 = private constant [182 x i8] c"Assert fail: dev_id == T.tvm_struct_get(B_handle, 0, 9, \22int32\22), Argument main.B_handle.device_id has an unsatisfied constraint: dev_id == T.tvm_struct_get(B_handle, 0, 9, \22int32\22)\00", align 1
@.str.23 = private constant [103 x i8] c"Assert fail: 4 == T.tvm_struct_get(C_handle, 0, 4, \22int32\22), main.C_handle.ndim is expected to equal 4\00", align 1
@.str.24 = private constant [237 x i8] c"Assert fail: T.tvm_struct_get(C_handle, 0, 5, \22uint8\22) == T.uint8(0) and T.tvm_struct_get(C_handle, 0, 6, \22uint8\22) == T.uint8(32) and T.tvm_struct_get(C_handle, 0, 7, \22uint16\22) == T.uint16(1), main.C_handle.dtype is expected to be int32\00", align 1
@.str.25 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_C_handle_shape[0]) == 1, Argument main.C_handle.shape[0] has an unsatisfied constraint: 1 == T.Cast(\22int32\22, main_C_handle_shape[0])\00", align 1
@.str.26 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_C_handle_shape[1]) == 8, Argument main.C_handle.shape[1] has an unsatisfied constraint: 8 == T.Cast(\22int32\22, main_C_handle_shape[1])\00", align 1
@.str.27 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_C_handle_shape[2]) == 1, Argument main.C_handle.shape[2] has an unsatisfied constraint: 1 == T.Cast(\22int32\22, main_C_handle_shape[2])\00", align 1
@.str.28 = private constant [167 x i8] c"Assert fail: T.Cast(\22int32\22, main_C_handle_shape[3]) == 8, Argument main.C_handle.shape[3] has an unsatisfied constraint: 8 == T.Cast(\22int32\22, main_C_handle_shape[3])\00", align 1
@.str.29 = private constant [164 x i8] c"Assert fail: 1 == T.Cast(\22int32\22, main_C_handle_strides[3]) and 8 == T.Cast(\22int32\22, main_C_handle_strides[1]), main.C_handle.strides: expected to be compact array\00", align 1
@.str.30 = private constant [196 x i8] c"Assert fail: T.uint64(0) == T.tvm_struct_get(C_handle, 0, 8, \22uint64\22), Argument main.C_handle.byte_offset has an unsatisfied constraint: T.uint64(0) == T.tvm_struct_get(C_handle, 0, 8, \22uint64\22)\00", align 1
@.str.31 = private constant [178 x i8] c"Assert fail: T.tvm_struct_get(C_handle, 0, 10, \22int32\22) == 12, Argument main.C_handle.device_type has an unsatisfied constraint: 12 == T.tvm_struct_get(C_handle, 0, 10, \22int32\22)\00", align 1
@.str.32 = private constant [182 x i8] c"Assert fail: dev_id == T.tvm_struct_get(C_handle, 0, 9, \22int32\22), Argument main.C_handle.device_id has an unsatisfied constraint: dev_id == T.tvm_struct_get(C_handle, 0, 9, \22int32\22)\00", align 1
@.tvm_func.__tvm_set_device = internal unnamed_addr global i8* null, align 8
@.str.33 = private constant [17 x i8] c"__tvm_set_device\00", align 1
@__tvm_main__ = weak dllexport local_unnamed_addr constant [5 x i8] c"main\00", align 1
@llvm.global_ctors = appending global [0 x { i32, void ()*, i8* }] zeroinitializer

define dllexport i32 @main(i8* noalias nocapture readonly %args, i32* noalias nocapture readonly %arg_type_ids, i32 %num_args, i8* noalias nocapture readnone %out_ret_value, i32* noalias nocapture readnone %out_ret_tcode, i8* noalias nocapture readnone %resource_handle) local_unnamed_addr #0 !dbg !5 {
entry:
  call void @llvm.dbg.value(metadata i8* %args, metadata !12, metadata !DIExpression()), !dbg !18
  call void @llvm.dbg.value(metadata i32* %arg_type_ids, metadata !13, metadata !DIExpression()), !dbg !18
  call void @llvm.dbg.value(metadata i32 %num_args, metadata !14, metadata !DIExpression()), !dbg !18
  call void @llvm.dbg.value(metadata i8* %out_ret_value, metadata !15, metadata !DIExpression()), !dbg !18
  call void @llvm.dbg.value(metadata i32* %out_ret_tcode, metadata !16, metadata !DIExpression()), !dbg !18
  call void @llvm.dbg.value(metadata i8* %resource_handle, metadata !17, metadata !DIExpression()), !dbg !18
  %0 = alloca i8*, align 8, !dbg !18
  %stack_value_void_ptr87 = alloca [3 x %0], align 8, !dbg !18
  %stack_tcode88 = alloca [3 x i32], align 4, !dbg !18
  %stack_tcode88.sub = getelementptr inbounds [3 x i32], [3 x i32]* %stack_tcode88, i64 0, i64 0
  %stack_value_void_ptr87.sub = getelementptr inbounds [3 x %0], [3 x %0]* %stack_value_void_ptr87, i64 0, i64 0
  %ctx_cache_ = tail call i8* @RSATTLSCommandHandle(), !dbg !18
  %1 = icmp eq i32 %num_args, 3, !dbg !18
  br i1 %1, label %assert_end, label %assert_fail, !dbg !18, !prof !19

assert_fail:                                      ; preds = %entry
  %2 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %2(i8* getelementptr inbounds ([55 x i8], [55 x i8]* @.str, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end:                                       ; preds = %entry
  %A_handle.code = load i32, i32* %arg_type_ids, align 4, !dbg !18, !tbaa !23
  %3 = getelementptr inbounds i32, i32* %arg_type_ids, i64 1, !dbg !18
  %B_handle.code = load i32, i32* %3, align 4, !dbg !18, !tbaa !34
  %4 = getelementptr inbounds i32, i32* %arg_type_ids, i64 2, !dbg !18
  %C_handle.code = load i32, i32* %4, align 4, !dbg !18, !tbaa !36
  %5 = bitcast i8* %args to %1**, !dbg !18
  %A_handle89 = load %1*, %1** %5, align 8, !dbg !18
  %6 = getelementptr inbounds i8, i8* %args, i64 8, !dbg !18
  %7 = bitcast i8* %6 to %1**, !dbg !18
  %B_handle90 = load %1*, %1** %7, align 8, !dbg !18
  %8 = getelementptr inbounds i8, i8* %args, i64 16, !dbg !18
  %9 = bitcast i8* %8 to %1**, !dbg !18
  %C_handle91 = load %1*, %1** %9, align 8, !dbg !18
  %10 = bitcast %1* %A_handle89 to i32**, !dbg !18
  %A_void_ptr92 = load i32*, i32** %10, align 8, !dbg !18
  %ptrint = ptrtoint i32* %A_void_ptr92 to i64, !dbg !18
  %maskedptr = and i64 %ptrint, 63, !dbg !18
  %maskcond = icmp eq i64 %maskedptr, 0, !dbg !18
  tail call void @llvm.assume(i1 %maskcond), !dbg !18
  %11 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 4, !dbg !18
  %main.A_handle.shape = load i64*, i64** %11, align 8, !dbg !18
  %12 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 5, !dbg !18
  %main.A_handle.strides = load i64*, i64** %12, align 8, !dbg !18
  %13 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 1, i32 1, !dbg !18
  %dev_id = load i32, i32* %13, align 4, !dbg !18
  %14 = bitcast %1* %B_handle90 to i32**, !dbg !18
  %B_void_ptr93 = load i32*, i32** %14, align 8, !dbg !18
  %ptrint1 = ptrtoint i32* %B_void_ptr93 to i64, !dbg !18
  %maskedptr2 = and i64 %ptrint1, 63, !dbg !18
  %maskcond3 = icmp eq i64 %maskedptr2, 0, !dbg !18
  tail call void @llvm.assume(i1 %maskcond3), !dbg !18
  %15 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 4, !dbg !18
  %main.B_handle.shape = load i64*, i64** %15, align 8, !dbg !18
  %16 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 5, !dbg !18
  %main.B_handle.strides = load i64*, i64** %16, align 8, !dbg !18
  %17 = bitcast %1* %C_handle91 to i32**, !dbg !18
  %C_void_ptr94 = load i32*, i32** %17, align 8, !dbg !18
  %ptrint4 = ptrtoint i32* %C_void_ptr94 to i64, !dbg !18
  %maskedptr5 = and i64 %ptrint4, 63, !dbg !18
  %maskcond6 = icmp eq i64 %maskedptr5, 0, !dbg !18
  tail call void @llvm.assume(i1 %maskcond6), !dbg !18
  %18 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 4, !dbg !18
  %main.C_handle.shape = load i64*, i64** %18, align 8, !dbg !18
  %19 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 5, !dbg !18
  %main.C_handle.strides = load i64*, i64** %19, align 8, !dbg !18
  switch i32 %A_handle.code, label %assert_fail7 [
    i32 13, label %assert_end8
    i32 7, label %assert_end8
    i32 4, label %assert_end8
    i32 3, label %assert_end8
  ], !dbg !18

assert_fail7:                                     ; preds = %assert_end
  %20 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %20(i8* getelementptr inbounds ([134 x i8], [134 x i8]* @.str.1, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end8:                                      ; preds = %assert_end, %assert_end, %assert_end, %assert_end
  switch i32 %B_handle.code, label %assert_fail9 [
    i32 13, label %assert_end10
    i32 7, label %assert_end10
    i32 4, label %assert_end10
    i32 3, label %assert_end10
  ], !dbg !18

assert_fail9:                                     ; preds = %assert_end8
  %21 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %21(i8* getelementptr inbounds ([134 x i8], [134 x i8]* @.str.2, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end10:                                     ; preds = %assert_end8, %assert_end8, %assert_end8, %assert_end8
  switch i32 %C_handle.code, label %assert_fail11 [
    i32 13, label %assert_end12
    i32 7, label %assert_end12
    i32 4, label %assert_end12
    i32 3, label %assert_end12
  ], !dbg !18

assert_fail11:                                    ; preds = %assert_end10
  %22 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %22(i8* getelementptr inbounds ([134 x i8], [134 x i8]* @.str.3, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end12:                                     ; preds = %assert_end10, %assert_end10, %assert_end10, %assert_end10
  %23 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 2, !dbg !18
  %24 = load i32, i32* %23, align 4, !dbg !18
  %25 = icmp eq i32 %24, 4, !dbg !18
  br i1 %25, label %assert_end16, label %assert_fail13, !dbg !18, !prof !19

assert_fail13:                                    ; preds = %assert_end12
  %26 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %26(i8* getelementptr inbounds ([103 x i8], [103 x i8]* @.str.4, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end16:                                     ; preds = %assert_end12
  %27 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 3, i32 2, !dbg !18
  %28 = load i16, i16* %27, align 2, !dbg !18
  %29 = icmp eq i16 %28, 1, !dbg !18
  %30 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 3, i32 1, !dbg !18
  %31 = load i8, i8* %30, align 1, !dbg !18
  %32 = icmp eq i8 %31, 32, !dbg !18
  %33 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 3, i32 0, !dbg !18
  %34 = load i8, i8* %33, align 1, !dbg !18
  %35 = icmp eq i8 %34, 0, !dbg !18
  %36 = and i1 %32, %35, !dbg !18
  %37 = and i1 %29, %36, !dbg !18
  br i1 %37, label %assert_end18, label %assert_fail17, !dbg !18, !prof !19

assert_fail17:                                    ; preds = %assert_end16
  %38 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %38(i8* getelementptr inbounds ([237 x i8], [237 x i8]* @.str.5, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end18:                                     ; preds = %assert_end16
  %39 = load i64, i64* %main.A_handle.shape, align 8, !dbg !18, !tbaa !39
  %40 = trunc i64 %39 to i32, !dbg !18
  %41 = icmp eq i32 %40, 1, !dbg !18
  br i1 %41, label %assert_end20, label %assert_fail19, !dbg !18, !prof !19

assert_fail19:                                    ; preds = %assert_end18
  %42 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %42(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.6, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end20:                                     ; preds = %assert_end18
  %43 = getelementptr inbounds i64, i64* %main.A_handle.shape, i64 1, !dbg !18
  %44 = load i64, i64* %43, align 8, !dbg !18, !tbaa !49
  %45 = trunc i64 %44 to i32, !dbg !18
  %46 = icmp eq i32 %45, 1, !dbg !18
  br i1 %46, label %assert_end22, label %assert_fail21, !dbg !18, !prof !19

assert_fail21:                                    ; preds = %assert_end20
  %47 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %47(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.7, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end22:                                     ; preds = %assert_end20
  %48 = getelementptr inbounds i64, i64* %main.A_handle.shape, i64 2, !dbg !18
  %49 = load i64, i64* %48, align 8, !dbg !18, !tbaa !51
  %50 = trunc i64 %49 to i32, !dbg !18
  %51 = icmp eq i32 %50, 8, !dbg !18
  br i1 %51, label %assert_end24, label %assert_fail23, !dbg !18, !prof !19

assert_fail23:                                    ; preds = %assert_end22
  %52 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %52(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.8, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end24:                                     ; preds = %assert_end22
  %53 = getelementptr inbounds i64, i64* %main.A_handle.shape, i64 3, !dbg !18
  %54 = load i64, i64* %53, align 8, !dbg !18, !tbaa !54
  %55 = trunc i64 %54 to i32, !dbg !18
  %56 = icmp eq i32 %55, 8, !dbg !18
  br i1 %56, label %assert_end26, label %assert_fail25, !dbg !18, !prof !19

assert_fail25:                                    ; preds = %assert_end24
  %57 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %57(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.9, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end26:                                     ; preds = %assert_end24
  %58 = icmp eq i64* %main.A_handle.strides, null, !dbg !18
  br i1 %58, label %if_end, label %if_then, !dbg !18, !prof !56

if_then:                                          ; preds = %assert_end26
  %59 = getelementptr inbounds i64, i64* %main.A_handle.strides, i64 2, !dbg !18
  %60 = load i64, i64* %59, align 8, !dbg !18, !tbaa !57
  %61 = trunc i64 %60 to i32, !dbg !18
  %62 = icmp eq i32 %61, 8, !dbg !18
  %63 = getelementptr inbounds i64, i64* %main.A_handle.strides, i64 3, !dbg !18
  %64 = load i64, i64* %63, align 8, !dbg !18, !tbaa !67
  %65 = trunc i64 %64 to i32, !dbg !18
  %66 = icmp eq i32 %65, 1, !dbg !18
  %67 = and i1 %62, %66, !dbg !18
  br i1 %67, label %if_end, label %assert_fail27, !dbg !18, !prof !19

if_end:                                           ; preds = %assert_end26, %if_then
  %68 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 6, !dbg !18
  %69 = load i64, i64* %68, align 8, !dbg !18
  %70 = icmp eq i64 %69, 0, !dbg !18
  br i1 %70, label %assert_end30, label %assert_fail29, !dbg !18, !prof !19

assert_fail27:                                    ; preds = %if_then
  %71 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %71(i8* getelementptr inbounds ([164 x i8], [164 x i8]* @.str.10, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_fail29:                                    ; preds = %if_end
  %72 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %72(i8* getelementptr inbounds ([196 x i8], [196 x i8]* @.str.11, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end30:                                     ; preds = %if_end
  %73 = getelementptr inbounds %1, %1* %A_handle89, i64 0, i32 1, i32 0, !dbg !18
  %74 = load i32, i32* %73, align 4, !dbg !18
  %75 = icmp eq i32 %74, 12, !dbg !18
  br i1 %75, label %assert_end32, label %assert_fail31, !dbg !18, !prof !19

assert_fail31:                                    ; preds = %assert_end30
  %76 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %76(i8* getelementptr inbounds ([178 x i8], [178 x i8]* @.str.12, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end32:                                     ; preds = %assert_end30
  %77 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 2, !dbg !18
  %78 = load i32, i32* %77, align 4, !dbg !18
  %79 = icmp eq i32 %78, 4, !dbg !18
  br i1 %79, label %assert_end36, label %assert_fail33, !dbg !18, !prof !19

assert_fail33:                                    ; preds = %assert_end32
  %80 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %80(i8* getelementptr inbounds ([103 x i8], [103 x i8]* @.str.13, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end36:                                     ; preds = %assert_end32
  %81 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 3, i32 2, !dbg !18
  %82 = load i16, i16* %81, align 2, !dbg !18
  %83 = icmp eq i16 %82, 1, !dbg !18
  %84 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 3, i32 1, !dbg !18
  %85 = load i8, i8* %84, align 1, !dbg !18
  %86 = icmp eq i8 %85, 32, !dbg !18
  %87 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 3, i32 0, !dbg !18
  %88 = load i8, i8* %87, align 1, !dbg !18
  %89 = icmp eq i8 %88, 0, !dbg !18
  %90 = and i1 %86, %89, !dbg !18
  %91 = and i1 %83, %90, !dbg !18
  br i1 %91, label %assert_end38, label %assert_fail37, !dbg !18, !prof !19

assert_fail37:                                    ; preds = %assert_end36
  %92 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %92(i8* getelementptr inbounds ([237 x i8], [237 x i8]* @.str.14, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end38:                                     ; preds = %assert_end36
  %93 = load i64, i64* %main.B_handle.shape, align 8, !dbg !18, !tbaa !69
  %94 = trunc i64 %93 to i32, !dbg !18
  %95 = icmp eq i32 %94, 1, !dbg !18
  br i1 %95, label %assert_end40, label %assert_fail39, !dbg !18, !prof !19

assert_fail39:                                    ; preds = %assert_end38
  %96 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %96(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.15, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end40:                                     ; preds = %assert_end38
  %97 = getelementptr inbounds i64, i64* %main.B_handle.shape, i64 1, !dbg !18
  %98 = load i64, i64* %97, align 8, !dbg !18, !tbaa !79
  %99 = trunc i64 %98 to i32, !dbg !18
  %100 = icmp eq i32 %99, 1, !dbg !18
  br i1 %100, label %assert_end42, label %assert_fail41, !dbg !18, !prof !19

assert_fail41:                                    ; preds = %assert_end40
  %101 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %101(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.16, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end42:                                     ; preds = %assert_end40
  %102 = getelementptr inbounds i64, i64* %main.B_handle.shape, i64 2, !dbg !18
  %103 = load i64, i64* %102, align 8, !dbg !18, !tbaa !81
  %104 = trunc i64 %103 to i32, !dbg !18
  %105 = icmp eq i32 %104, 8, !dbg !18
  br i1 %105, label %assert_end44, label %assert_fail43, !dbg !18, !prof !19

assert_fail43:                                    ; preds = %assert_end42
  %106 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %106(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.17, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end44:                                     ; preds = %assert_end42
  %107 = getelementptr inbounds i64, i64* %main.B_handle.shape, i64 3, !dbg !18
  %108 = load i64, i64* %107, align 8, !dbg !18, !tbaa !84
  %109 = trunc i64 %108 to i32, !dbg !18
  %110 = icmp eq i32 %109, 8, !dbg !18
  br i1 %110, label %assert_end46, label %assert_fail45, !dbg !18, !prof !19

assert_fail45:                                    ; preds = %assert_end44
  %111 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %111(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.18, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end46:                                     ; preds = %assert_end44
  %112 = icmp eq i64* %main.B_handle.strides, null, !dbg !18
  br i1 %112, label %if_end48, label %if_then47, !dbg !18, !prof !56

if_then47:                                        ; preds = %assert_end46
  %113 = getelementptr inbounds i64, i64* %main.B_handle.strides, i64 2, !dbg !18
  %114 = load i64, i64* %113, align 8, !dbg !18, !tbaa !86
  %115 = trunc i64 %114 to i32, !dbg !18
  %116 = icmp eq i32 %115, 8, !dbg !18
  %117 = getelementptr inbounds i64, i64* %main.B_handle.strides, i64 3, !dbg !18
  %118 = load i64, i64* %117, align 8, !dbg !18, !tbaa !96
  %119 = trunc i64 %118 to i32, !dbg !18
  %120 = icmp eq i32 %119, 1, !dbg !18
  %121 = and i1 %116, %120, !dbg !18
  br i1 %121, label %if_end48, label %assert_fail49, !dbg !18, !prof !19

if_end48:                                         ; preds = %assert_end46, %if_then47
  %122 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 6, !dbg !18
  %123 = load i64, i64* %122, align 8, !dbg !18
  %124 = icmp eq i64 %123, 0, !dbg !18
  br i1 %124, label %assert_end52, label %assert_fail51, !dbg !18, !prof !19

assert_fail49:                                    ; preds = %if_then47
  %125 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %125(i8* getelementptr inbounds ([164 x i8], [164 x i8]* @.str.19, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_fail51:                                    ; preds = %if_end48
  %126 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %126(i8* getelementptr inbounds ([196 x i8], [196 x i8]* @.str.20, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end52:                                     ; preds = %if_end48
  %127 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 1, i32 0, !dbg !18
  %128 = load i32, i32* %127, align 4, !dbg !18
  %129 = icmp eq i32 %128, 12, !dbg !18
  br i1 %129, label %assert_end54, label %assert_fail53, !dbg !18, !prof !19

assert_fail53:                                    ; preds = %assert_end52
  %130 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %130(i8* getelementptr inbounds ([178 x i8], [178 x i8]* @.str.21, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end54:                                     ; preds = %assert_end52
  %131 = getelementptr inbounds %1, %1* %B_handle90, i64 0, i32 1, i32 1, !dbg !18
  %132 = load i32, i32* %131, align 4, !dbg !18
  %133 = icmp eq i32 %dev_id, %132, !dbg !18
  br i1 %133, label %assert_end56, label %assert_fail55, !dbg !18, !prof !19

assert_fail55:                                    ; preds = %assert_end54
  %134 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %134(i8* getelementptr inbounds ([182 x i8], [182 x i8]* @.str.22, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end56:                                     ; preds = %assert_end54
  %135 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 2, !dbg !18
  %136 = load i32, i32* %135, align 4, !dbg !18
  %137 = icmp eq i32 %136, 4, !dbg !18
  br i1 %137, label %assert_end60, label %assert_fail57, !dbg !18, !prof !19

assert_fail57:                                    ; preds = %assert_end56
  %138 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %138(i8* getelementptr inbounds ([103 x i8], [103 x i8]* @.str.23, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end60:                                     ; preds = %assert_end56
  %139 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 3, i32 2, !dbg !18
  %140 = load i16, i16* %139, align 2, !dbg !18
  %141 = icmp eq i16 %140, 1, !dbg !18
  %142 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 3, i32 1, !dbg !18
  %143 = load i8, i8* %142, align 1, !dbg !18
  %144 = icmp eq i8 %143, 32, !dbg !18
  %145 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 3, i32 0, !dbg !18
  %146 = load i8, i8* %145, align 1, !dbg !18
  %147 = icmp eq i8 %146, 0, !dbg !18
  %148 = and i1 %144, %147, !dbg !18
  %149 = and i1 %141, %148, !dbg !18
  br i1 %149, label %assert_end62, label %assert_fail61, !dbg !18, !prof !19

assert_fail61:                                    ; preds = %assert_end60
  %150 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %150(i8* getelementptr inbounds ([237 x i8], [237 x i8]* @.str.24, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end62:                                     ; preds = %assert_end60
  %151 = load i64, i64* %main.C_handle.shape, align 8, !dbg !18, !tbaa !98
  %152 = trunc i64 %151 to i32, !dbg !18
  %153 = icmp eq i32 %152, 1, !dbg !18
  br i1 %153, label %assert_end64, label %assert_fail63, !dbg !18, !prof !19

assert_fail63:                                    ; preds = %assert_end62
  %154 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %154(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.25, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end64:                                     ; preds = %assert_end62
  %155 = getelementptr inbounds i64, i64* %main.C_handle.shape, i64 1, !dbg !18
  %156 = load i64, i64* %155, align 8, !dbg !18, !tbaa !108
  %157 = trunc i64 %156 to i32, !dbg !18
  %158 = icmp eq i32 %157, 8, !dbg !18
  br i1 %158, label %assert_end66, label %assert_fail65, !dbg !18, !prof !19

assert_fail65:                                    ; preds = %assert_end64
  %159 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %159(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.26, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end66:                                     ; preds = %assert_end64
  %160 = getelementptr inbounds i64, i64* %main.C_handle.shape, i64 2, !dbg !18
  %161 = load i64, i64* %160, align 8, !dbg !18, !tbaa !110
  %162 = trunc i64 %161 to i32, !dbg !18
  %163 = icmp eq i32 %162, 1, !dbg !18
  br i1 %163, label %assert_end68, label %assert_fail67, !dbg !18, !prof !19

assert_fail67:                                    ; preds = %assert_end66
  %164 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %164(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.27, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end68:                                     ; preds = %assert_end66
  %165 = getelementptr inbounds i64, i64* %main.C_handle.shape, i64 3, !dbg !18
  %166 = load i64, i64* %165, align 8, !dbg !18, !tbaa !113
  %167 = trunc i64 %166 to i32, !dbg !18
  %168 = icmp eq i32 %167, 8, !dbg !18
  br i1 %168, label %assert_end70, label %assert_fail69, !dbg !18, !prof !19

assert_fail69:                                    ; preds = %assert_end68
  %169 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %169(i8* getelementptr inbounds ([167 x i8], [167 x i8]* @.str.28, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end70:                                     ; preds = %assert_end68
  %170 = icmp eq i64* %main.C_handle.strides, null, !dbg !18
  br i1 %170, label %if_end72, label %if_then71, !dbg !18, !prof !56

if_then71:                                        ; preds = %assert_end70
  %171 = getelementptr inbounds i64, i64* %main.C_handle.strides, i64 1, !dbg !18
  %172 = load i64, i64* %171, align 8, !dbg !18, !tbaa !115
  %173 = trunc i64 %172 to i32, !dbg !18
  %174 = icmp eq i32 %173, 8, !dbg !18
  %175 = getelementptr inbounds i64, i64* %main.C_handle.strides, i64 3, !dbg !18
  %176 = load i64, i64* %175, align 8, !dbg !18, !tbaa !125
  %177 = trunc i64 %176 to i32, !dbg !18
  %178 = icmp eq i32 %177, 1, !dbg !18
  %179 = and i1 %174, %178, !dbg !18
  br i1 %179, label %if_end72, label %assert_fail73, !dbg !18, !prof !19

if_end72:                                         ; preds = %assert_end70, %if_then71
  %180 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 6, !dbg !18
  %181 = load i64, i64* %180, align 8, !dbg !18
  %182 = icmp eq i64 %181, 0, !dbg !18
  br i1 %182, label %assert_end76, label %assert_fail75, !dbg !18, !prof !19

assert_fail73:                                    ; preds = %if_then71
  %183 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %183(i8* getelementptr inbounds ([164 x i8], [164 x i8]* @.str.29, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_fail75:                                    ; preds = %if_end72
  %184 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %184(i8* getelementptr inbounds ([196 x i8], [196 x i8]* @.str.30, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end76:                                     ; preds = %if_end72
  %185 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 1, i32 0, !dbg !18
  %186 = load i32, i32* %185, align 4, !dbg !18
  %187 = icmp eq i32 %186, 12, !dbg !18
  br i1 %187, label %assert_end78, label %assert_fail77, !dbg !18, !prof !19

assert_fail77:                                    ; preds = %assert_end76
  %188 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %188(i8* getelementptr inbounds ([178 x i8], [178 x i8]* @.str.31, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end78:                                     ; preds = %assert_end76
  %189 = getelementptr inbounds %1, %1* %C_handle91, i64 0, i32 1, i32 1, !dbg !18
  %190 = load i32, i32* %189, align 4, !dbg !18
  %191 = icmp eq i32 %dev_id, %190, !dbg !18
  br i1 %191, label %assert_end80, label %assert_fail79, !dbg !18, !prof !19

assert_fail79:                                    ; preds = %assert_end78
  %192 = load void (i8*)*, void (i8*)** @__TVMAPISetLastError, align 8, !dbg !18, !tbaa !20
  tail call void %192(i8* getelementptr inbounds ([182 x i8], [182 x i8]* @.str.32, i64 0, i64 0)), !dbg !18
  ret i32 -1, !dbg !18

assert_end80:                                     ; preds = %assert_end78
  %193 = bitcast [3 x %0]* %stack_value_void_ptr87 to i64*, !dbg !18
  store i64 12, i64* %193, align 8, !dbg !18
  store i32 0, i32* %stack_tcode88.sub, align 4, !dbg !18, !tbaa !128
  %194 = sext i32 %dev_id to i64, !dbg !18
  %195 = getelementptr inbounds [3 x %0], [3 x %0]* %stack_value_void_ptr87, i64 0, i64 1, !dbg !18
  %196 = bitcast %0* %195 to i64*, !dbg !18
  store i64 %194, i64* %196, align 8, !dbg !18
  %197 = getelementptr inbounds [3 x i32], [3 x i32]* %stack_tcode88, i64 0, i64 1, !dbg !18
  store i32 0, i32* %197, align 4, !dbg !18, !tbaa !139
  %198 = getelementptr inbounds [3 x %0], [3 x %0]* %stack_value_void_ptr87, i64 0, i64 2, !dbg !18
  %199 = getelementptr inbounds [3 x i32], [3 x i32]* %stack_tcode88, i64 0, i64 2, !dbg !18
  %200 = load i32 (i8*, %0*, i32*, i32, %0*, i32*)*, i32 (i8*, %0*, i32*, i32, %0*, i32*)** @__TVMFuncCall, align 8, !dbg !18, !tbaa !20
  %201 = load i8*, i8** @.tvm_func.__tvm_set_device, align 8, !dbg !18
  %202 = icmp eq i8* %201, null, !dbg !18
  br i1 %202, label %handle_init, label %handle_init_end, !dbg !18, !prof !56

handle_init:                                      ; preds = %assert_end80
  %203 = load i8*, i8** @__tvm_module_ctx, align 8, !dbg !18, !tbaa !20
  %204 = load i32 (i8*, i8*, i8**)*, i32 (i8*, i8*, i8**)** @__TVMBackendGetFuncFromEnv, align 8, !dbg !18, !tbaa !20
  %205 = call i32 %204(i8* %203, i8* getelementptr inbounds ([17 x i8], [17 x i8]* @.str.33, i64 0, i64 0), i8** nonnull %0), !dbg !18
  %206 = icmp eq i32 %205, 0, !dbg !18
  br i1 %206, label %call_end, label %call_fail, !dbg !18, !prof !19

handle_init_end:                                  ; preds = %assert_end80, %call_end
  %207 = phi i8* [ %201, %assert_end80 ], [ %210, %call_end ], !dbg !18
  %208 = call i32 %200(i8* %207, %0* nonnull %stack_value_void_ptr87.sub, i32* nonnull %stack_tcode88.sub, i32 2, %0* nonnull %198, i32* nonnull %199), !dbg !18
  %209 = icmp eq i32 %208, 0, !dbg !18
  br i1 %209, label %call_end82, label %call_fail, !dbg !18, !prof !19

call_fail:                                        ; preds = %call_end82, %handle_init_end, %handle_init
  %merge = phi i32 [ %205, %handle_init ], [ %208, %handle_init_end ], [ 0, %call_end82 ]
  ret i32 %merge, !dbg !18

call_end:                                         ; preds = %handle_init
  %210 = load i8*, i8** %0, align 8, !dbg !18
  store i8* %210, i8** @.tvm_func.__tvm_set_device, align 8, !dbg !18
  br label %handle_init_end, !dbg !18

call_end82:                                       ; preds = %handle_init_end
  call fastcc void @main_compute_(i8* %ctx_cache_, i32* %A_void_ptr92, i32* %B_void_ptr93, i32* %C_void_ptr94), !dbg !18
  br label %call_fail
}

declare i8* @RSATTLSCommandHandle() local_unnamed_addr

; Function Attrs: nounwind willreturn
declare void @llvm.assume(i1) #1

; Function Attrs: noinline
define internal fastcc void @main_compute_(i8* noalias %0, i32* noalias align 64 %1, i32* noalias align 64 %2, i32* noalias align 64 %3) unnamed_addr #2 {
entry:
  %4 = tail call i32 @RSATLoadBuffer2D(i8* %0, i32* %1, i32 0, i32 32, i32 1, i32 32, i32 0, i32 0, i32 0, i32 0, i32 0, i32 1)
  %5 = tail call i32 @RSATDepPush(i8* %0, i32 1, i32 3)
  %6 = tail call i32 @RSATDepPop(i8* %0, i32 1, i32 3)
  %7 = tail call i32 @RSATStoreInitBuffer2D(i8* %0, i32 0, i32 32, i32 1, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0, i32 6)
  %8 = tail call i32 @RSATDepPush(i8* %0, i32 3, i32 1)
  %9 = tail call i32 @RSATDepPop(i8* %0, i32 3, i32 1)
  %10 = tail call i32 @RSATLoadBuffer2D(i8* %0, i32* %2, i32 0, i32 32, i32 1, i32 32, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0)
  %11 = tail call i32 @RSATDepPush(i8* %0, i32 1, i32 4)
  %12 = tail call i32 @RSATDepPop(i8* %0, i32 1, i32 4)
  %13 = tail call i32 @RSATExternAff(i8* %0, i32 629390, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0, i32 359276, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0)
  %14 = tail call i32 @RSATExternCfg(i8* %0, i32 708429, i32 15351)
  %15 = tail call i32 @RSATDepPush(i8* %0, i32 4, i32 2)
  %16 = tail call i32 @RSATDepPop(i8* %0, i32 4, i32 2)
  %17 = tail call i32 @RSATCompLoad(i8* %0, i32 1, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0, i32 359276, i32 15351, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0)
  %18 = tail call i32 @RSATComp(i8* %0, i32 0, i32 1, i32 0, i32 0, i32 1, i32 0, i32 3, i32 629390, i32 708429, i32 0, i32 0, i32 0, i32 0, i32 0, i32 0)
  %19 = tail call i32 @RSATDepPush(i8* %0, i32 2, i32 3)
  %20 = tail call i32 @RSATDepPop(i8* %0, i32 2, i32 3)
  %21 = tail call i32 @RSATStoreBuffer2D(i8* %0, i32 0, i32 2, i32* %3, i32 0, i32 32, i32 1, i32 32)
  %22 = tail call i32 @RSATSynchronize(i8* %0, i32 -2147483648)
  ret void
}

declare i32 @RSATLoadBuffer2D(i8*, i32*, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32) local_unnamed_addr

declare i32 @RSATDepPush(i8*, i32, i32) local_unnamed_addr

declare i32 @RSATDepPop(i8*, i32, i32) local_unnamed_addr

declare i32 @RSATStoreInitBuffer2D(i8*, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32) local_unnamed_addr

declare i32 @RSATExternAff(i8*, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32) local_unnamed_addr

declare i32 @RSATExternCfg(i8*, i32, i32) local_unnamed_addr

declare i32 @RSATCompLoad(i8*, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32) local_unnamed_addr

declare i32 @RSATComp(i8*, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32, i32) local_unnamed_addr

declare i32 @RSATStoreBuffer2D(i8*, i32, i32, i32*, i32, i32, i32, i32) local_unnamed_addr

declare i32 @RSATSynchronize(i8*, i32) local_unnamed_addr

; Function Attrs: nounwind readnone
define weak dso_local i16 @__truncsfhf2(float %a0) local_unnamed_addr #3 section ".text.tvm.fp16.conv" {
b0:
  %v0 = bitcast float %a0 to i32
  %v1 = and i32 %v0, 2147483647
  %v2 = add nsw i32 %v1, -947912704
  %v3 = add nsw i32 %v1, -1199570944
  %v4 = icmp ult i32 %v2, %v3
  br i1 %v4, label %b1, label %b5

b1:                                               ; preds = %b0
  %v5 = lshr i32 %v0, 13
  %v6 = and i32 %v5, 65535
  %v7 = add nuw nsw i32 %v6, -114688
  %v8 = and i32 %v0, 8191
  %v9 = icmp ugt i32 %v8, 4096
  br i1 %v9, label %b2, label %b3

b2:                                               ; preds = %b1
  %v10 = add nuw nsw i32 %v6, -114687
  br label %b13

b3:                                               ; preds = %b1
  %v11 = icmp eq i32 %v8, 4096
  br i1 %v11, label %b4, label %b13

b4:                                               ; preds = %b3
  %v12 = and i32 %v7, 65535
  %v13 = and i32 %v5, 1
  %v14 = add nuw nsw i32 %v12, %v13
  br label %b13

b5:                                               ; preds = %b0
  %v15 = icmp ugt i32 %v1, 2139095040
  br i1 %v15, label %b6, label %b7

b6:                                               ; preds = %b5
  %v16 = lshr i32 %v0, 13
  %v17 = and i32 %v16, 511
  %v18 = or i32 %v17, 32256
  br label %b13

b7:                                               ; preds = %b5
  %v19 = icmp ugt i32 %v1, 1199570943
  br i1 %v19, label %b13, label %b8

b8:                                               ; preds = %b7
  %v20 = icmp ult i32 %v1, 754974720
  br i1 %v20, label %b13, label %b9

b9:                                               ; preds = %b8
  %v21 = lshr i32 %v1, 23
  %v22 = sub nsw i32 113, %v21
  %v23 = and i32 %v0, 8388607
  %v24 = or i32 %v23, 8388608
  %v25 = add nsw i32 %v21, -81
  %v26 = shl i32 %v24, %v25
  %v27 = icmp ne i32 %v26, 0
  %v28 = lshr i32 %v24, %v22
  %v29 = zext i1 %v27 to i32
  %v30 = lshr i32 %v28, 13
  %v31 = and i32 %v28, 8191
  %v32 = or i32 %v31, %v29
  %v33 = icmp ugt i32 %v32, 4096
  br i1 %v33, label %b10, label %b11

b10:                                              ; preds = %b9
  %v34 = add nuw nsw i32 %v30, 1
  br label %b13

b11:                                              ; preds = %b9
  %v35 = icmp eq i32 %v32, 4096
  br i1 %v35, label %b12, label %b13

b12:                                              ; preds = %b11
  %v36 = and i32 %v30, 1
  %v37 = add nuw nsw i32 %v36, %v30
  br label %b13

b13:                                              ; preds = %b12, %b11, %b10, %b8, %b7, %b6, %b4, %b3, %b2
  %v38 = phi i32 [ %v18, %b6 ], [ %v10, %b2 ], [ %v14, %b4 ], [ %v7, %b3 ], [ 31744, %b7 ], [ 0, %b8 ], [ %v34, %b10 ], [ %v37, %b12 ], [ %v30, %b11 ]
  %v39 = lshr i32 %v0, 16
  %v40 = and i32 %v39, 32768
  %v41 = or i32 %v38, %v40
  %vlast = trunc i32 %v41 to i16
  ret i16 %vlast
}

; Function Attrs: nounwind readnone
define weak dso_local float @__extendhfsf2(i16 %a0) local_unnamed_addr #3 section ".text.tvm.fp16.conv" {
b0:
  %v1 = and i16 %a0, 32767
  %v2 = zext i16 %v1 to i32
  %v3 = add nsw i16 %v1, -1024
  %v4 = icmp ult i16 %v3, 30720
  br i1 %v4, label %b1, label %b2

b1:                                               ; preds = %b0
  %v5 = shl nuw nsw i32 %v2, 13
  %v6 = add nuw nsw i32 %v5, 939524096
  br label %b6

b2:                                               ; preds = %b0
  %v7 = icmp ugt i16 %v1, 31743
  br i1 %v7, label %b3, label %b4

b3:                                               ; preds = %b2
  %v8 = shl nuw nsw i32 %v2, 13
  %v9 = or i32 %v8, 2139095040
  br label %b6

b4:                                               ; preds = %b2
  %v10 = icmp eq i16 %v1, 0
  br i1 %v10, label %b6, label %b5

b5:                                               ; preds = %b4
  %v11 = icmp ult i16 %v1, 256
  %v12 = lshr i32 %v2, 8
  %v13 = select i1 %v11, i32 %v2, i32 %v12
  %v14 = select i1 %v11, i32 32, i32 24
  %v15 = icmp ult i32 %v13, 16
  %v16 = lshr i32 %v13, 4
  %v17 = add nsw i32 %v14, -4
  %v18 = select i1 %v15, i32 %v13, i32 %v16
  %v19 = select i1 %v15, i32 %v14, i32 %v17
  %v20 = icmp ult i32 %v18, 4
  %v21 = lshr i32 %v18, 2
  %v22 = add nsw i32 %v19, -2
  %v23 = select i1 %v20, i32 %v18, i32 %v21
  %v24 = select i1 %v20, i32 %v19, i32 %v22
  %v25 = icmp ult i32 %v23, 2
  %v26 = sub nsw i32 0, %v23
  %v27 = select i1 %v25, i32 %v26, i32 -2
  %v28 = add nsw i32 %v27, %v24
  %v29 = add nsw i32 %v28, -8
  %v30 = shl i32 %v2, %v29
  %v31 = xor i32 %v30, 8388608
  %v32 = shl i32 %v28, 23
  %v33 = sub i32 1124073472, %v32
  %v34 = or i32 %v31, %v33
  br label %b6

b6:                                               ; preds = %b5, %b4, %b3, %b1
  %v35 = phi i32 [ %v6, %b1 ], [ %v9, %b3 ], [ %v34, %b5 ], [ 0, %b4 ]
  %v36 = and i16 %a0, -32768
  %v37 = zext i16 %v36 to i32
  %v38 = shl nuw i32 %v37, 16
  %v39 = or i32 %v35, %v38
  %v40 = bitcast i32 %v39 to float
  ret float %v40
}

; Function Attrs: nounwind readnone speculatable willreturn
declare void @llvm.dbg.value(metadata, metadata, metadata) #4

attributes #0 = { "target-cpu"="generic" }
attributes #1 = { nounwind willreturn }
attributes #2 = { noinline "target-cpu"="generic" }
attributes #3 = { nounwind readnone "target-cpu"="generic" "target-features" }
attributes #4 = { nounwind readnone speculatable willreturn }

!llvm.dbg.cu = !{!0}
!llvm.module.flags = !{!3, !4}

!0 = distinct !DICompileUnit(language: DW_LANG_C, file: !1, producer: "TVM", isOptimized: false, runtimeVersion: 0, emissionKind: FullDebug, enums: !2)
!1 = !DIFile(filename: "main.tir", directory: ".")
!2 = !{}
!3 = !{i32 2, !"tvm_target", !"llvm -mtriple=x86_64-pc-linux-gnu"}
!4 = !{i32 4, !"Debug Info Version", i32 3}
!5 = distinct !DISubprogram(name: "main.tir", scope: !1, file: !1, type: !6, spFlags: DISPFlagLocalToUnit | DISPFlagDefinition | DISPFlagOptimized, unit: !0, retainedNodes: !11)
!6 = !DISubroutineType(types: !7)
!7 = !{!8, !9, !10, !8, !9, !10, !9}
!8 = !DIBasicType(name: "int32", size: 32, encoding: DW_ATE_signed)
!9 = !DIDerivedType(tag: DW_TAG_pointer_type, baseType: null)
!10 = !DIDerivedType(tag: DW_TAG_pointer_type, baseType: !8)
!11 = !{!12, !13, !14, !15, !16, !17}
!12 = !DILocalVariable(name: "arg1", arg: 1, scope: !5, file: !1, type: !9)
!13 = !DILocalVariable(name: "arg2", arg: 2, scope: !5, file: !1, type: !10)
!14 = !DILocalVariable(name: "arg3", arg: 3, scope: !5, file: !1, type: !8)
!15 = !DILocalVariable(name: "arg4", arg: 4, scope: !5, file: !1, type: !9)
!16 = !DILocalVariable(name: "arg5", arg: 5, scope: !5, file: !1, type: !10)
!17 = !DILocalVariable(name: "arg6", arg: 6, scope: !5, file: !1, type: !9)
!18 = !DILocation(line: 0, scope: !5)
!19 = !{!"branch_weights", i32 1048576, i32 1}
!20 = !{!21, !21, i64 0}
!21 = !{!"ctx_ptr", !22, i64 0}
!22 = !{!"tvm-tbaa"}
!23 = !{!24, !24, i64 0}
!24 = !{!"0x3554530.w4.b0", !25, i64 0}
!25 = !{!"0x3554530.w8.b0", !26, i64 0}
!26 = !{!"0x3554530.w16.b0", !27, i64 0}
!27 = !{!"0x3554530.w32.b0", !28, i64 0}
!28 = !{!"0x3554530.w64.b0", !29, i64 0}
!29 = !{!"0x3554530.w128.b0", !30, i64 0}
!30 = !{!"0x3554530.w256.b0", !31, i64 0}
!31 = !{!"0x3554530.w512.b0", !32, i64 0}
!32 = !{!"0x3554530.w1024.b0", !33, i64 0}
!33 = !{!"0x3554530", !22, i64 0}
!34 = !{!35, !35, i64 0}
!35 = !{!"0x3554530.w4.b4", !25, i64 0}
!36 = !{!37, !37, i64 0}
!37 = !{!"0x3554530.w4.b8", !38, i64 0}
!38 = !{!"0x3554530.w8.b8", !26, i64 0}
!39 = !{!40, !40, i64 0}
!40 = !{!"0x2ed8ab0.w8.b0", !41, i64 0}
!41 = !{!"0x2ed8ab0.w16.b0", !42, i64 0}
!42 = !{!"0x2ed8ab0.w32.b0", !43, i64 0}
!43 = !{!"0x2ed8ab0.w64.b0", !44, i64 0}
!44 = !{!"0x2ed8ab0.w128.b0", !45, i64 0}
!45 = !{!"0x2ed8ab0.w256.b0", !46, i64 0}
!46 = !{!"0x2ed8ab0.w512.b0", !47, i64 0}
!47 = !{!"0x2ed8ab0.w1024.b0", !48, i64 0}
!48 = !{!"0x2ed8ab0", !22, i64 0}
!49 = !{!50, !50, i64 0}
!50 = !{!"0x2ed8ab0.w8.b8", !41, i64 0}
!51 = !{!52, !52, i64 0}
!52 = !{!"0x2ed8ab0.w8.b16", !53, i64 0}
!53 = !{!"0x2ed8ab0.w16.b16", !42, i64 0}
!54 = !{!55, !55, i64 0}
!55 = !{!"0x2ed8ab0.w8.b24", !53, i64 0}
!56 = !{!"branch_weights", i32 1, i32 1048576}
!57 = !{!58, !58, i64 0}
!58 = !{!"0x2a07c30.w8.b16", !59, i64 0}
!59 = !{!"0x2a07c30.w16.b16", !60, i64 0}
!60 = !{!"0x2a07c30.w32.b0", !61, i64 0}
!61 = !{!"0x2a07c30.w64.b0", !62, i64 0}
!62 = !{!"0x2a07c30.w128.b0", !63, i64 0}
!63 = !{!"0x2a07c30.w256.b0", !64, i64 0}
!64 = !{!"0x2a07c30.w512.b0", !65, i64 0}
!65 = !{!"0x2a07c30.w1024.b0", !66, i64 0}
!66 = !{!"0x2a07c30", !22, i64 0}
!67 = !{!68, !68, i64 0}
!68 = !{!"0x2a07c30.w8.b24", !59, i64 0}
!69 = !{!70, !70, i64 0}
!70 = !{!"0x2a9d9e0.w8.b0", !71, i64 0}
!71 = !{!"0x2a9d9e0.w16.b0", !72, i64 0}
!72 = !{!"0x2a9d9e0.w32.b0", !73, i64 0}
!73 = !{!"0x2a9d9e0.w64.b0", !74, i64 0}
!74 = !{!"0x2a9d9e0.w128.b0", !75, i64 0}
!75 = !{!"0x2a9d9e0.w256.b0", !76, i64 0}
!76 = !{!"0x2a9d9e0.w512.b0", !77, i64 0}
!77 = !{!"0x2a9d9e0.w1024.b0", !78, i64 0}
!78 = !{!"0x2a9d9e0", !22, i64 0}
!79 = !{!80, !80, i64 0}
!80 = !{!"0x2a9d9e0.w8.b8", !71, i64 0}
!81 = !{!82, !82, i64 0}
!82 = !{!"0x2a9d9e0.w8.b16", !83, i64 0}
!83 = !{!"0x2a9d9e0.w16.b16", !72, i64 0}
!84 = !{!85, !85, i64 0}
!85 = !{!"0x2a9d9e0.w8.b24", !83, i64 0}
!86 = !{!87, !87, i64 0}
!87 = !{!"0x13f2460.w8.b16", !88, i64 0}
!88 = !{!"0x13f2460.w16.b16", !89, i64 0}
!89 = !{!"0x13f2460.w32.b0", !90, i64 0}
!90 = !{!"0x13f2460.w64.b0", !91, i64 0}
!91 = !{!"0x13f2460.w128.b0", !92, i64 0}
!92 = !{!"0x13f2460.w256.b0", !93, i64 0}
!93 = !{!"0x13f2460.w512.b0", !94, i64 0}
!94 = !{!"0x13f2460.w1024.b0", !95, i64 0}
!95 = !{!"0x13f2460", !22, i64 0}
!96 = !{!97, !97, i64 0}
!97 = !{!"0x13f2460.w8.b24", !88, i64 0}
!98 = !{!99, !99, i64 0}
!99 = !{!"0x29ebcc0.w8.b0", !100, i64 0}
!100 = !{!"0x29ebcc0.w16.b0", !101, i64 0}
!101 = !{!"0x29ebcc0.w32.b0", !102, i64 0}
!102 = !{!"0x29ebcc0.w64.b0", !103, i64 0}
!103 = !{!"0x29ebcc0.w128.b0", !104, i64 0}
!104 = !{!"0x29ebcc0.w256.b0", !105, i64 0}
!105 = !{!"0x29ebcc0.w512.b0", !106, i64 0}
!106 = !{!"0x29ebcc0.w1024.b0", !107, i64 0}
!107 = !{!"0x29ebcc0", !22, i64 0}
!108 = !{!109, !109, i64 0}
!109 = !{!"0x29ebcc0.w8.b8", !100, i64 0}
!110 = !{!111, !111, i64 0}
!111 = !{!"0x29ebcc0.w8.b16", !112, i64 0}
!112 = !{!"0x29ebcc0.w16.b16", !101, i64 0}
!113 = !{!114, !114, i64 0}
!114 = !{!"0x29ebcc0.w8.b24", !112, i64 0}
!115 = !{!116, !116, i64 0}
!116 = !{!"0x2ac15e0.w8.b8", !117, i64 0}
!117 = !{!"0x2ac15e0.w16.b0", !118, i64 0}
!118 = !{!"0x2ac15e0.w32.b0", !119, i64 0}
!119 = !{!"0x2ac15e0.w64.b0", !120, i64 0}
!120 = !{!"0x2ac15e0.w128.b0", !121, i64 0}
!121 = !{!"0x2ac15e0.w256.b0", !122, i64 0}
!122 = !{!"0x2ac15e0.w512.b0", !123, i64 0}
!123 = !{!"0x2ac15e0.w1024.b0", !124, i64 0}
!124 = !{!"0x2ac15e0", !22, i64 0}
!125 = !{!126, !126, i64 0}
!126 = !{!"0x2ac15e0.w8.b24", !127, i64 0}
!127 = !{!"0x2ac15e0.w16.b16", !118, i64 0}
!128 = !{!129, !129, i64 0}
!129 = !{!"0x351e260.w4.b0", !130, i64 0}
!130 = !{!"0x351e260.w8.b0", !131, i64 0}
!131 = !{!"0x351e260.w16.b0", !132, i64 0}
!132 = !{!"0x351e260.w32.b0", !133, i64 0}
!133 = !{!"0x351e260.w64.b0", !134, i64 0}
!134 = !{!"0x351e260.w128.b0", !135, i64 0}
!135 = !{!"0x351e260.w256.b0", !136, i64 0}
!136 = !{!"0x351e260.w512.b0", !137, i64 0}
!137 = !{!"0x351e260.w1024.b0", !138, i64 0}
!138 = !{!"0x351e260", !22, i64 0}
!139 = !{!140, !140, i64 0}
!140 = !{!"0x351e260.w4.b4", !130, i64 0}

