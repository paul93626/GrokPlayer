# 필수 작업: 기본 브랜치를 `main`으로 바꾸기

현재 저장소의 기본 브랜치는 `initial-import`입니다. 첫 푸시를 `main`으로 할 수 없어서(보호 브랜치 푸시 제한) 이 이름으로 올라갔습니다. 아래 작업을 한 번 해 주세요. 끝나면 이 파일은 지워도 됩니다.

## 체크리스트

- [ ] 1. GitHub에서 브랜치 이름 바꾸기
- [ ] 2. 로컬 저장소를 새 이름에 맞추기
- [ ] 3. 확인
- [ ] 4. (선택) 이 파일 삭제

## 1. GitHub에서 브랜치 이름 바꾸기

둘 중 하나만 하면 됩니다.

**웹에서**
1. [저장소 브랜치 페이지](https://github.com/paul93626/GrokPlayer/branches)를 엽니다.
2. `initial-import` 줄 오른쪽의 연필 아이콘(Rename branch)을 누릅니다.
3. 새 이름에 `main`을 입력하고 **Rename branch**를 누릅니다.

기본 브랜치의 이름을 바꾸면 기본 브랜치 설정도 `main`으로 함께 바뀝니다. 연필 아이콘이 보이지 않으면 Settings → General → Default branch의 연필 아이콘으로도 바꿀 수 있습니다.

**GitHub CLI로** (`gh auth login`이 되어 있을 때)

```powershell
gh api -X POST repos/paul93626/GrokPlayer/branches/initial-import/rename -f new_name=main
```

## 2. 로컬 저장소를 새 이름에 맞추기

프로젝트 폴더에서 실행합니다.

```powershell
git branch -m initial-import main
git fetch origin
git branch -u origin/main main
git remote set-head origin -a
```

## 3. 확인

```powershell
git status -sb          # "## main...origin/main" 이 보이면 정상
git ls-remote origin    # refs/heads/main 이 보이고 initial-import 는 없어야 함
```

GitHub 저장소 첫 화면의 브랜치 선택 버튼에 `main`이 표시되면 끝입니다.

## 4. (선택) 이 파일 삭제

```powershell
git rm TODO_MAIN_BRANCH.md
git commit -m "Remove branch rename checklist"
git push origin main
```

이 푸시는 직접 해 주세요.
